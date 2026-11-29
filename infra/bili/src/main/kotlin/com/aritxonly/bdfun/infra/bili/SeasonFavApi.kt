package com.aritxonly.bdfun.infra.bili

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

/** 只认关系接口 data 里的布尔字段；缺失或类型不符一律当未订阅。 */
internal fun mapSeasonFav(data: JSONObject): Boolean = data.opt("season_fav") === true

/**
 * UGC 合集订阅。官网视频页用 archive/relation 的 season_fav 读当前账号订阅态，
 * 用 fav/season/fav|unfav 写；两个端点都只接受 Web Cookie，参数走表单。
 * 这里只做协议转发，字段含义由官网脚本与社区客户端交叉核对得出。
 */

/** 读取订阅态：未登录或字段缺失时返回 false，不抛错阻断页面。 */
internal suspend fun BiliApiContext.seasonFavState(bvid: String, aid: Long): Boolean =
    withContext(Dispatchers.IO) {
        if (!isLoggedIn || bvid.isBlank() || aid <= 0L) return@withContext false
        try {
            val data = dataRequest(
                "/x/web-interface/archive/relation",
                mapOf("bvid" to bvid, "aid" to aid.toString()),
            )
            mapSeasonFav(data)
        } catch (e: BiliException) {
            if (e.code == -101) false else throw e
        }
    }

/** 订阅或取消订阅整个合集。 */
internal suspend fun BiliApiContext.setSeasonFav(seasonId: Long, enabled: Boolean) =
    withContext(Dispatchers.IO) {
        if (seasonId <= 0L) throw BiliException(-400, "合集 ID 无效")
        postRequest(
            if (enabled) "/x/v3/fav/season/fav" else "/x/v3/fav/season/unfav",
            mapOf("platform" to "web", "season_id" to seasonId.toString(), "csrf" to csrf),
        )
        Unit
    }
