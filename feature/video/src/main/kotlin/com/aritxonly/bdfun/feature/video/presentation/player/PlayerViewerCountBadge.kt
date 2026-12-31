package com.aritxonly.bdfun.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * 画面右下角常驻的「xx人正在看」。控件弹出时让位：那里是进度条和全屏按钮，
 * 而且全屏控件左上角、半屏视频下方的信息行已有同一个数字。
 * 贴着底边放，空降助手和缓存命中提示都在它上方，不会叠在一起。
 */
@Composable
internal fun BoxScope.PlayerViewerCountBadge(
    presentation: VideoPlayerPresentation, ui: VideoPlayerUiStateHolder, enabled: Boolean,
) {
    val controlsVisible by ui.controlsVisible
    val audioOnly by ui.fsAudioOnly
    val scrubbing by ui.fsScrubbing
    val panel by ui.fsPanel
    val inputOpen by ui.fsInputOpen
    val fullscreen = presentation.fullscreen
    val text = viewerText(presentation.fullscreenInfo)
    AnimatedVisibility(
        visible = enabled && text.isNotEmpty() && !presentation.pictureInPicture && !controlsVisible &&
            !audioOnly && !scrubbing && panel == FullscreenPanel.None && !inputOpen,
        enter = fadeIn(), exit = fadeOut(),
        // 全屏多留一些，避开屏幕圆角。
        modifier = Modifier.align(Alignment.BottomEnd)
            .padding(end = if (fullscreen) 24.dp else 8.dp, bottom = if (fullscreen) 14.dp else 8.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .background(Color.Black.copy(alpha = 0.35f), RoundedCornerShape(8.dp))
                .padding(horizontal = 7.dp, vertical = 3.dp),
        ) {
            ViewerGlyph()
            Spacer(Modifier.width(4.dp))
            Text(text, color = Color.White.copy(alpha = 0.86f), fontSize = 11.sp, maxLines = 1)
        }
    }
}
