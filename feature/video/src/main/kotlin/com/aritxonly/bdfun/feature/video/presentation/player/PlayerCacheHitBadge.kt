package com.aritxonly.bdfun.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aritxonly.bdfun.core.application.PlaybackController
import kotlinx.coroutines.delay

/** 命中磁盘缓存的提示停留时长。 */
private const val CACHE_HIT_BADGE_MS = 3_000L

/**
 * 打开的视频已有磁盘缓存（之前看过或预下载过）时，在画面右下角短暂提示「已从缓存播放 xx%」；
 * xx% 是视频轨已在磁盘上的比例。没命中不显示任何东西。每次打开只提示一次。
 */
@Composable
internal fun BoxScope.PlayerCacheHitBadge(playback: PlaybackController, fullscreen: Boolean, pictureInPicture: Boolean) {
    val state by playback.state.collectAsState()
    val hit = state.cacheHit
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(hit?.revision) {
        if (hit == null) { visible = false; return@LaunchedEffect }
        visible = true
        delay(CACHE_HIT_BADGE_MS)
        visible = false
    }
    AnimatedVisibility(
        visible = visible && hit != null && !pictureInPicture,
        enter = fadeIn(), exit = fadeOut(),
        modifier = Modifier.align(Alignment.BottomEnd)
            // 让开底部进度条/控件条。
            .padding(end = 12.dp, bottom = if (fullscreen) 72.dp else 48.dp),
    ) {
        val percent = hit?.percent ?: -1
        Text(
            text = if (percent > 0) "已从缓存播放 · $percent%" else "已从缓存播放",
            color = Color.White,
            fontSize = 11.sp,
            modifier = Modifier
                .background(Color.Black.copy(alpha = 0.55f), RoundedCornerShape(8.dp))
                .padding(horizontal = 8.dp, vertical = 4.dp),
        )
    }
}
