package com.aritxonly.bdfun.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember

@Composable
internal fun rememberVideoCollapseHost(): VideoCollapseHost {
    val page = LocalVideoPageState.current
    return remember(page) {
        // 折叠看评论只是临时藏起播放器，不是离开页面：用 allowResume=false，
        // 否则会置位"返回后续播"标志。该标志只在 ON_RESUME 消费，展开展开走的是
        // togglePlayback，不会被清掉；用户手动暂停、锁屏后被充电点亮屏幕唤醒时，
        // ON_RESUME 就会把暂停的视频误恢复播放（隐藏音频逻辑下表现为只出声）。
        VideoCollapseHost({ page.commentThreadVisible }, { page.pauseAll(false) },
            page.dependencies.background::togglePlayPause, { page.playerCollapseScroll = it })
    }
}
