package com.aritxonly.bdfun.ui

import android.os.SystemClock
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aritxonly.bdfun.core.application.PlaybackController
import com.aritxonly.bdfun.core.application.PlaybackPhase
import com.aritxonly.bdfun.core.domain.WEAK_NETWORK_HINT_LINGER_MS
import com.aritxonly.bdfun.core.domain.WeakNetworkDetector
import com.aritxonly.bdfun.core.domain.isNetworkMediaUrl
import com.aritxonly.teak.common.icons.AppGlyph
import kotlinx.coroutines.delay
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Close

/**
 * 弱网缓冲时在右上角提示改看缓存视频。右下角留给空降助手和缓存命中提示。
 * 手动关掉后，同一个视频（同一分 P）不再弹。
 */
@Composable
internal fun BoxScope.PlayerWeakNetworkHint(
    playback: PlaybackController, media: VideoMediaInput, presentation: VideoPlayerPresentation,
    ui: VideoPlayerUiStateHolder, accentColor: Color, onOpenCache: () -> Unit,
) {
    val cid = presentation.fullscreenInfo.currentCid
    val state = playback.state.collectAsState()
    // 暂停中的缓冲用户感觉不到，不算卡顿。
    val stalled by remember(playback) {
        derivedStateOf { state.value.phase == PlaybackPhase.Buffering && state.value.playWhenReady }
    }
    val fromNetwork = isNetworkMediaUrl(media.quality?.videoUrl)
    val detector = remember(media.bvid, cid) { WeakNetworkDetector() }
    var dismissed by remember(media.bvid, cid) { mutableStateOf(false) }
    var visible by remember(media.bvid, cid) { mutableStateOf(false) }
    LaunchedEffect(detector, stalled, fromNetwork) {
        if (!fromNetwork) {
            visible = false
        } else if (stalled) {
            delay(detector.onStallStarted(SystemClock.elapsedRealtime()))
            visible = true
        } else {
            detector.onStallEnded(SystemClock.elapsedRealtime())
            delay(WEAK_NETWORK_HINT_LINGER_MS)
            visible = false
        }
    }
    val fullscreen = presentation.fullscreen
    val locked by ui.fsLocked
    val panel by ui.fsPanel
    // 锁屏时点不到；全屏侧边面板打开时会盖住右上角。
    val blocked = presentation.pictureInPicture || (fullscreen && (locked || panel != FullscreenPanel.None))
    AnimatedVisibility(
        visible = visible && !dismissed && !blocked,
        enter = fadeIn(), exit = fadeOut(),
        modifier = Modifier.align(Alignment.TopEnd)
            .then(if (fullscreen || presentation.immersiveStatusBar) Modifier.statusBarsPadding() else Modifier)
            // 让开顶部操作按钮。
            .padding(end = if (fullscreen) 24.dp else 10.dp, top = if (fullscreen) 62.dp else 50.dp),
    ) {
        WeakNetworkHintCard(accentColor, onDismiss = { dismissed = true }, onOpenCache = {
            dismissed = true
            onOpenCache()
        })
    }
}

@Composable
private fun WeakNetworkHintCard(accentColor: Color, onDismiss: () -> Unit, onOpenCache: () -> Unit) {
    // 叉叉在左下角，链接在右侧，中间隔着文字，避免误触。
    Row(
        modifier = Modifier.background(Color.Black.copy(alpha = 0.66f), RoundedCornerShape(12.dp)),
        verticalAlignment = Alignment.Bottom,
    ) {
        Box(
            modifier = Modifier
                .clickable(interactionSource = null, indication = null, onClick = onDismiss)
                .size(36.dp),
            contentAlignment = Alignment.Center,
        ) {
            AppGlyph(MiuixIcons.Close, Color.White.copy(alpha = 0.8f), size = 14.dp, contentDescription = "关闭提示")
        }
        Column(Modifier.padding(top = 8.dp)) {
            Text("网络环境不好", color = Color.White, fontSize = 12.sp, modifier = Modifier.padding(end = 12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("试试观看", color = Color.White, fontSize = 12.sp)
                Text(
                    text = "缓存视频 ›",
                    color = accentColor,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    textDecoration = TextDecoration.Underline,
                    modifier = Modifier
                        .clickable(interactionSource = null, indication = null, onClick = onOpenCache)
                        .padding(start = 6.dp, end = 12.dp, top = 8.dp, bottom = 9.dp),
                )
            }
        }
    }
}
