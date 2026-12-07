package com.aritxonly.bdfun.presentation.cast

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aritxonly.bdfun.AppGraph
import com.aritxonly.teak.common.icons.AppGlyph
import com.aritxonly.teak.common.icons.LucideIcons
import kotlin.math.roundToInt

/**
 * 投屏悬浮控制器：投屏中浮在视频页上，可拖动，松手贴到最近边缘并收成小胶囊；
 * 点小胶囊展开完整控件（停止 / ±15s / 音量 ±）。手机端保持静音，音量按钮只改电视。
 *
 * 放在 scaffold 的 overlay slot（BoxScope），盖在播放器之上。位置只在本页组合内保存——
 * 退出视频页再回来会回到右上角默认位置，避免记住位置后找不到控件。
 */
@Composable
internal fun BoxScope.CastStatusPill() {
    val session = AppGraph.castSession
    val state by session.state.collectAsState()
    if (state.status != CastStatus.Playing) return
    val density = LocalDensity.current

    var collapsed by remember { mutableStateOf(false) }
    var offsetX by remember { mutableStateOf(0f) }
    var offsetY by remember { mutableStateOf(0f) }
    var pillWidth by remember { mutableStateOf(0f) }
    var parentWidth by remember { mutableStateOf(0f) }
    var positioned by remember { mutableStateOf(false) }

    LaunchedEffect(parentWidth, pillWidth) {
        // 首次拿到父宽度后把控件摆到右上角；之后只认用户拖动的位置。
        if (!positioned && parentWidth > 0f && pillWidth > 0f) {
            offsetX = (parentWidth - pillWidth - with(density) { 16.dp.toPx() }).coerceAtLeast(0f)
            positioned = true
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onSizeChanged { parentWidth = it.width.toFloat() },
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
            shadowElevation = 4.dp,
            modifier = Modifier
                .align(Alignment.TopStart)
                .statusBarsPadding()
                .padding(top = 8.dp)
                .offset { IntOffset(offsetX.roundToInt(), offsetY.roundToInt()) }
                .onSizeChanged { pillWidth = it.width.toFloat() }
                .castPillDrag(parentWidth, pillWidth, density, { offsetX }, { offsetY }) { x, y ->
                    offsetX = x
                    offsetY = y
                },
        ) {
            CastPillContent(session, state, collapsed) { collapsed = !collapsed }
        }
    }
}

/** 拖动后贴到最近边缘；手势依赖父宽与胶囊宽，作为 key 保证拿到最新值。 */
private fun Modifier.castPillDrag(
    parentWidth: Float, pillWidth: Float, density: androidx.compose.ui.unit.Density,
    currentX: () -> Float, currentY: () -> Float, onMove: (Float, Float) -> Unit,
): Modifier = pointerInput(parentWidth, pillWidth) {
    val edgePadding = with(density) { 16.dp.toPx() }
    val gap = with(density) { 8.dp.toPx() }
    detectDragGestures(
        onDragEnd = {
            val maxRight = (parentWidth - pillWidth - edgePadding).coerceAtLeast(0f)
            val x = if (currentX() + pillWidth / 2f < parentWidth / 2f) edgePadding else maxRight
            onMove(x, currentY())
        },
        onDrag = { change, delta ->
            change.consume()
            val x = (currentX() + delta.x).coerceIn(0f, (parentWidth - pillWidth - gap).coerceAtLeast(0f))
            val y = (currentY() + delta.y).coerceIn(0f, 600f)
            onMove(x, y)
        },
    )
}

@Composable
private fun CastPillContent(
    session: com.aritxonly.bdfun.presentation.cast.CastSessionController,
    state: CastSessionState,
    collapsed: Boolean,
    onToggleCollapse: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier.size(40.dp, 34.dp).clickable(onClick = onToggleCollapse),
            contentAlignment = Alignment.Center,
        ) {
            AppGlyph(icon = LucideIcons.Cast, tint = colors.onPrimaryContainer, size = 20.dp)
        }
        AnimatedVisibility(
            visible = !collapsed,
            enter = fadeIn() + expandHorizontally(),
            exit = fadeOut() + shrinkHorizontally(),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = if (state.reconnecting) "重连中…" else state.device?.name.orEmpty(),
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.width(72.dp),
                )
                Spacer(Modifier.width(4.dp))
                CastControlButton("-15s") { session.seek((state.positionSec - 15).coerceAtLeast(0)) }
                Spacer(Modifier.width(4.dp))
                CastControlButton("+15s") { session.seek(state.positionSec + 15) }
                Spacer(Modifier.width(4.dp))
                CastControlButton("音量-") { session.adjustVolume(-5) }
                Spacer(Modifier.width(2.dp))
                CastControlButton("音量+") { session.adjustVolume(5) }
                Spacer(Modifier.width(4.dp))
                CastControlButton("×") { session.disconnect() }
            }
        }
        AnimatedVisibility(visible = collapsed) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Spacer(Modifier.width(4.dp))
                Text(
                    text = if (state.reconnecting) "重连中" else "投屏中",
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 1,
                )
            }
        }
    }
}

/** 投屏遥控按钮：48×36dp 的明确点击区，比原来的纯文字大一圈。 */
@Composable
private fun CastControlButton(label: String, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Box(
        modifier = Modifier
            .size(48.dp, 36.dp)
            .background(colors.onPrimaryContainer.copy(alpha = 0.12f), RoundedCornerShape(12.dp))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = colors.onPrimaryContainer,
            fontSize = if (label.startsWith("音量")) 11.sp else 14.sp,
            maxLines = 1,
        )
    }
}
