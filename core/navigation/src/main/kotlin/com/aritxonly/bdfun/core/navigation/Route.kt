package com.aritxonly.bdfun.core.navigation

import com.aritxonly.bdfun.core.model.video.VideoItem
import com.aritxonly.bdfun.core.model.feed.FeedItem

sealed interface Route {
    data class MessageInbox(val pageType: Int, val title: String) : Route
    data class MessageTools(val kind: String, val id: String = "", val type: Int = 0, val count: Int = 0,
        val navigation: com.aritxonly.bdfun.core.model.message.MessageNavigation = com.aritxonly.bdfun.core.model.message.MessageNavigation()) : Route
    data class Video(
        val bvid: String, val aid: Long = 0, val snapshot: VideoItem? = null,
        val fromVideoPage: Boolean = false,
        val commentRoot: Long = 0, val commentTarget: Long = 0, val seekMs: Long = 0,
        /** false：打开后先不播放（缓存页「详情」只看简介/评论），之后换集/清晰度照常按设置自动播放。 */
        val autoPlay: Boolean = true,
        /** true：即使本地有下载也按普通在线视频打开（缓存页「详情」：在线详情、推荐与最新弹幕）。 */
        val preferOnline: Boolean = false,
        /** true：打开后直接横屏全屏播放（缓存页点已下载视频）；退出全屏后是普通视频页。 */
        val startFullscreen: Boolean = false,
    ) : Route
    data class Space(val mid: Long) : Route
    data class Feed(val id: String, val snapshot: FeedItem? = null) : Route
    data class PrivateChat(
        val talkerId: Long, val sessionType: Int = 1, val name: String = "", val avatar: String = "",
        val unread: Int = 0, val maxSeqno: Long = 0,
    ) : Route
    /**
     * 投屏设备扫描页。带上正在看的视频标识与手机当前进度/清晰度：
     * 电视从手机这一刻的位置开始播，清晰度与手机保持一致。
     */
    data class Cast(
        val bvid: String = "", val cid: Long = 0,
        val startSec: Int = 0, val quality: Int = 0,
    ) : Route
}
