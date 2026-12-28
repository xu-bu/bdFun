package com.aritxonly.bdfun.infra.bili

import com.aritxonly.bdfun.core.model.video.SponsorSegment
import com.aritxonly.bdfun.infra.bili.mapper.mapSponsorSegmentsForVideo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okio.ByteString.Companion.encodeUtf8
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * BiliFlashDrop 社区的两个主节点（原 bsbsb.top 已于 2026-12-04 停服），按顺序尝试。
 * 名单见 https://github.com/BilibiliSponsorBlock/server_list ；节点会把部分请求 302 到社区镜像。
 */
internal val SPONSOR_SERVERS = listOf("https://bsb.prts.cc", "https://bsb.mugendaimewtype.com")

/**
 * 空降助手片段查询。只发送 BV 号 SHA-256 的前 4 位，本地再从同前缀的结果里挑出当前视频。
 *
 * 必须用不带 CookieJar 的客户端：请求会落到第三方镜像，而登录 CookieJar 会按名字存下任何站点
 * 返回的 Cookie，可能覆盖 B 站登录态。
 */
internal class SponsorSegmentClient(
    base: OkHttpClient,
    private val log: (String, String) -> Unit,
    private val servers: List<String> = SPONSOR_SERVERS,
) {
    // 片段晚到就错过了；单个节点不等满全局超时，尽快换下一个。
    private val http = BiliHttpClient(
        base.newBuilder().cookieJar(okhttp3.CookieJar.NO_COOKIES).callTimeout(6, TimeUnit.SECONDS).build(), false, log,
    )
    private val cache = SponsorSegmentCache()

    /** 全部节点失败时抛出且不缓存，下次进入视频会重试；「没有片段」是有效结果，会缓存。 */
    suspend fun load(bvid: String): List<SponsorSegment> = withContext(Dispatchers.IO) {
        if (bvid.isBlank()) return@withContext emptyList()
        cache.get(bvid)?.let { return@withContext it }
        val prefix = bvid.encodeUtf8().sha256().hex().take(4)
        for (server in servers) {
            cancellableCatching { request(server, prefix, bvid) }
                .onSuccess { cache.put(bvid, it); return@withContext it }
                .onFailure { log("SPONSOR", "node failed $server: ${it.message}") }
        }
        throw IOException("空降助手节点均不可用")
    }

    private suspend fun request(server: String, prefix: String, bvid: String): List<SponsorSegment> {
        val request = Request.Builder().url("$server/api/skipSegments/$prefix").header("User-Agent", BILI_UA).build()
        return http.await(request).use { response ->
            if (response.isNoSegments()) return@use emptyList()
            if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
            mapSponsorSegmentsForVideo(response.body?.string().orEmpty(), bvid)
        }
    }

    /** 协议里 404 表示没有片段；但停服后的 nginx 也回 404 网页，那是节点故障，不能当成没有。 */
    private fun Response.isNoSegments(): Boolean =
        code == 404 && header("Content-Type")?.startsWith("text/html", ignoreCase = true) != true
}
