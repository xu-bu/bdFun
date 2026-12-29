package com.aritxonly.bdfun.infra.bili

import com.aritxonly.bdfun.infra.bili.mapper.readFeedVideo
import com.aritxonly.bdfun.infra.bili.mapper.mapFeedVideo
import com.aritxonly.bdfun.infra.bili.mapper.readPopularPage
import com.aritxonly.bdfun.core.model.video.PopularPage
import com.aritxonly.bdfun.core.model.video.VideoItemExtras
import android.content.Context
import android.net.Uri
import android.text.Html
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.Dispatcher
import okhttp3.FormBody
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.URLEncoder
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import java.util.zip.GZIPInputStream
import java.util.zip.InflaterInputStream
import kotlin.math.roundToInt
import com.aritxonly.bdfun.core.domain.*
import com.aritxonly.bdfun.core.model.video.*
import com.aritxonly.bdfun.core.model.comment.*
import com.aritxonly.bdfun.core.model.user.*
import com.aritxonly.bdfun.core.model.feed.*
import com.aritxonly.bdfun.core.model.message.*
import com.aritxonly.bdfun.core.model.library.*
import com.aritxonly.bdfun.infra.bili.mapper.*
import com.aritxonly.bdfun.infra.bili.BILI_API as API
import com.aritxonly.bdfun.infra.bili.BILI_APP_API as APP_API
import com.aritxonly.bdfun.infra.bili.BILI_APP_UA as APP_UA
import com.aritxonly.bdfun.infra.bili.BILI_APP as APP
import com.aritxonly.bdfun.infra.bili.BILI_APP_KEY as APP_KEY
import com.aritxonly.bdfun.infra.bili.BILI_APP_SEC as APP_SEC
import com.aritxonly.bdfun.infra.bili.BILI_TV_APP_KEY as TV_APP_KEY
import com.aritxonly.bdfun.infra.bili.BILI_TV_APP_SEC as TV_APP_SEC
import com.aritxonly.bdfun.infra.bili.BILI_APP_HEADERS as APP_HEADERS
import com.aritxonly.bdfun.infra.bili.BILI_PASSPORT as PASSPORT
import com.aritxonly.bdfun.infra.bili.BILI_VC as VC
import com.aritxonly.bdfun.infra.bili.BILI_UA as UA
import com.aritxonly.bdfun.infra.bili.encodeBiliParameter as encode
import com.aritxonly.bdfun.infra.bili.biliMd5 as md5
import com.aritxonly.bdfun.infra.bili.biliImage as image
import com.aritxonly.bdfun.infra.bili.biliAvatar as avatar
import com.aritxonly.bdfun.infra.bili.cleanBiliHtml as cleanHtml
import com.aritxonly.bdfun.infra.bili.biliAidToBvid as aidToBvid
import com.aritxonly.bdfun.infra.bili.parseBiliCountText as parseCountText
import com.aritxonly.bdfun.infra.bili.parseBiliDurationText as parseDurationText
import com.aritxonly.bdfun.infra.bili.biliQualityLabel as qualityLabel

internal suspend fun BiliApiContext.recommend(freshIndex: Int = 1, web: Boolean = true): List<VideoItem> = withContext(Dispatchers.IO) {
    // 首页状态页码从 1 开始；PiliPlus / 上游的推荐刷新索引从 0 开始：下拉刷新发 0，
    // App 端据此带 pull=true，服务端会给一批新的推荐，而不是「第 1 页之后的下一页」。
    val requestIndex = (freshIndex - 1).coerceAtLeast(0)
    // App 端 access_key 没有（网页扫码登录 / 过期后已清掉）但网页登录还在：用 Web 推荐，它凭 Cookie 认账号，
    // 比不带账号的 App 推荐更贴近自己；没登录时保持原来的来源。
    val useWeb = preferWebRecommend(web, cookieJar.value("access_key").isNotBlank(), cookieJar.hasSession)
    var primaryError: Exception? = null
    val primary = try {
        if (useWeb) webRecommend(requestIndex) else appRecommend(requestIndex)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        primaryError = e
        emptyList()
    }
    if (primary.isNotEmpty()) {
        log(
            "FEED",
            "source=${if (useWeb) "web" else "app"} count=${primary.size} " +
                "first=${primary.firstOrNull()?.bvid}",
        )
        return@withContext primary
    }

    // 纯网络错误说明整个网络都不通，立刻报错，避免再用另一个接口白等一轮。
    val netError = primaryError
    if (netError is BiliException && netError.code == -1) throw netError

    // Web 推荐失败/为空时用 App 推荐兜底，反之亦然；总比整页空白强。
    val fallback = try {
        if (useWeb) appRecommend(requestIndex) else webRecommend(requestIndex)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        emptyList()
    }
    if (fallback.isNotEmpty()) {
        log(
            "FEED",
            "source=${if (useWeb) "web->app-fallback" else "app->web-fallback"} " +
                "count=${fallback.size} first=${fallback.firstOrNull()?.bvid}",
        )
        return@withContext fallback
    }
    if (primaryError != null) throw primaryError
    emptyList()
}

internal suspend fun BiliApiContext.webRecommend(freshIndex: Int): List<VideoItem> {
    val data = dataRequest(
        "/x/web-interface/wbi/index/top/feed/rcmd",
        // 与上游一致：brush 跟随刷新索引（原来固定 0，每次刷新都像在翻同一页），每次取 20 个。
        mapOf(
            "version" to "1",
            "fresh_type" to "4",
            "feed_version" to "V8",
            "fresh_idx" to freshIndex.toString(),
            "brush" to freshIndex.toString(),
            "homepage_ver" to "1",
            "ps" to "20",
        ),
        signed = true,
    )
    return mapFeedVideos(data, "item", this@webRecommend::parseFeedVideo)
}

internal suspend fun BiliApiContext.appRecommend(freshIndex: Int): List<VideoItem> {
    // App 推荐域名是 app.bilibili.com；用 api.bilibili.com 会 404，随后悄悄退回 Web 推荐。
    val params = homeAppParams(freshIndex)
    // 与上游 / PiliPlus 一致：带扫码登录时保存的 access_key 并做 App 签名，服务端才知道是哪个账号，
    // 按你的观看记录和关注推荐；没有 access_key（未登录或旧登录）时只签名，行为与原来相同。
    val sentAccessKey = cookieJar.value("access_key").isNotBlank()
    signAppParams(params)
    val data = try {
        dataRequest(
            "/x/v2/feed/index",
            params,
            base = APP,
            userAgent = BILI_APP_HD_UA,
            headers = appRecommendHeaders(),
        )
    } catch (failure: BiliException) {
        // access_key 过期（约半年）：丢掉它并提示重新扫码；本次由 recommend() 退回 Web 推荐，仍按账号推荐。
        if (sentAccessKey && isAppLoginExpired(failure.code)) {
            cookieJar.remove("access_key")
            appLoginExpired.value = true
            log("ACCOUNT", "app access_key expired code=${failure.code}")
        }
        throw failure
    }
    val mapped = mapAppRecommendations(data, ::cleanHtml)
    log("FEED", "app-raw=${mapped.rawCount} kept=${mapped.items.size}")
    return mapped.items
}

/** 设备指纹类请求头：buvid 取本地 cookie，其余字段与 PiliPlus 固定值一致。 */
internal fun BiliApiContext.appRecommendHeaders(): Map<String, String> = mapOf(
    "buvid" to cookieJar.value("buvid3"),
    "fp_local" to APP_RECOMMEND_FP,
    "fp_remote" to APP_RECOMMEND_FP,
    "session_id" to "11111111",
    "env" to "prod",
    "app-key" to "android_hd",
    "x-bili-trace-id" to BILI_APP_TRACE_ID,
    "x-bili-aurora-eid" to "",
    "x-bili-aurora-zone" to "",
    "bili-http-engine" to "cronet",
)

private const val APP_RECOMMEND_FP =
    "1111111111111111111111111111111111111111111111111111111111111111"

internal suspend fun BiliApiContext.dislikeRecommendation(video: VideoItem, reason: RecommendationReason) {
    if (video.appRecommendation) {
        check(cookieJar.value("access_key").isNotBlank()) { "请重新扫码登录以提交 App 推荐反馈" }
        val params = mutableMapOf("goto" to "av", "id" to video.aid.toString(),
            "reason_id" to reason.id.toString(), "build" to "1", "mobi_app" to "android")
        signAppParams(params)
        dataRequest("/x/feed/dislike", params, base = APP)
    } else {
        postRequest("/x/web-interface/feedback/dislike", mapOf(
            "app_id" to "100", "platform" to "5", "from_spmid" to "", "spmid" to "333.1007.0.0",
            "goto" to "av", "id" to video.aid.toString(), "mid" to video.ownerMid.toString(),
            "track_id" to video.recommendationTrackId, "feedback_page" to "1",
            "reason_id" to reason.id.toString(), "csrf" to csrf), tolerateEmptyBody = false)
    }
}

internal suspend fun BiliApiContext.popular(page: Int = 1): PopularPage = withContext(Dispatchers.IO) {
    val data = dataRequest(
        "/x/web-interface/popular",
        mapOf("pn" to page.toString(), "ps" to "20"),
    )
    readPopularPage(data)
}

internal suspend fun BiliApiContext.ranking(rid: Int = 0): List<VideoItem> = withContext(Dispatchers.IO) {
    val data = dataRequest(
        "/x/web-interface/ranking/v2",
        mapOf("rid" to rid.toString(), "type" to "all"),
    )
    mapFeedVideos(data, "list", this@ranking::parseFeedVideo)
}

// ---------------------------------------------------------------- video

internal fun BiliApiContext.parseFeedVideo(item: JSONObject): VideoItem? =
    readFeedVideo(item)?.let { mapFeedVideo(it, ::cleanHtml) }

/**
 * App 推荐参数，移植上游：身份统一为 HD 客户端（mobi_app=android_hd、build 9170300、HD 统计串），
 * 与扫码登录签发 access_key 的客户端一致；缺 device/fnval/flush 等字段时服务端会走降级推荐池。
 */
internal fun homeAppParams(freshIndex: Int) = mutableMapOf(
    "build" to "9170300",
    "c_locale" to "zh_CN",
    "channel" to "master",
    "column" to "2",
    "device" to "phone",
    "device_name" to "android",
    "device_type" to "0",
    "disable_rcmd" to "0",
    "flush" to "8",
    "fnval" to "976",
    "fnver" to "0",
    "force_host" to "2",
    "fourk" to "1",
    "guidance" to "1",
    "https_url_req" to "1",
    "idx" to freshIndex.toString(),
    "mobi_app" to "android_hd",
    "network" to "wifi",
    "platform" to "android",
    "player_net" to "1",
    "pull" to if (freshIndex == 0) "true" else "false",
    "qn" to "32",
    "recsys_mode" to "0",
    "s_locale" to "zh_CN",
    "splash_id" to "",
    "statistics" to """{"appId":5,"platform":3,"version":"9.17.0","abtest":""}""",
    "voice_balance" to "0",
)

/** App 接口说明 access_key 不能用了：-101 账号未登录、-2 Access Key 错误。 */
internal fun isAppLoginExpired(code: Int): Boolean = code == -101 || code == -2

/** 没有 App 端 access_key 但网页已登录时改用 Web 推荐（凭 Cookie 认账号）。 */
internal fun preferWebRecommend(web: Boolean, hasAccessKey: Boolean, hasWebSession: Boolean): Boolean =
    web || (!hasAccessKey && hasWebSession)
