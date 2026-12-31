package com.aritxonly.bdfun.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.kyant.shapes.Capsule

/**
 * 画中画小窗底部的进度条，不受「进度条常显」设置影响。
 * 小窗里应用收不到触摸，所以只显示、不能拖；快进快退用系统按钮。
 * 四周留边是为了避开小窗圆角；放在画面变换层之外，镜像、缩放、旋转画面时不跟着变形。
 */
@Composable
internal fun BoxScope.PlayerPipProgressBar(
    ui: VideoPlayerUiStateHolder, pictureInPicture: Boolean, accentColor: Color,
) {
    if (!pictureInPicture) return
    Box(
        modifier = Modifier
            .align(Alignment.BottomCenter)
            .fillMaxWidth()
            .padding(start = 12.dp, end = 12.dp, bottom = 8.dp)
            .height(3.dp)
            .clip(Capsule())
            // 位置只在绘制阶段读取：进度变化只重画这一条，不重组播放器。
            .drawBehind {
                val total = ui.progressDurationMs.longValue
                if (total <= 0L) return@drawBehind
                drawRect(Color.White.copy(alpha = 0.35f))
                val fraction = (ui.progressPositionMs.longValue.toFloat() / total).coerceIn(0f, 1f)
                drawRect(accentColor, size = Size(size.width * fraction, size.height))
            },
    )
}
