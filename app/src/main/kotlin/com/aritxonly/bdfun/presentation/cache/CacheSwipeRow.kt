package com.aritxonly.bdfun.ui

import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private val CacheDeleteWidth = 88.dp
private val CacheDeleteColor = Color(0xFFE5484D)

/**
 * 缓存条目的左滑删除层：向左拖露出红色删除键，松手吸附到展开/收起。
 *
 * 展开状态由调用方按条目持有，这里只负责手势与位移动画；管理模式（enabled=false）
 * 下完全禁用左滑，避免与批量勾选的手势互相干扰。
 */
@Composable
internal fun CacheSwipeRow(
    isRevealed: Boolean,
    onRevealChange: (Boolean) -> Unit,
    enabled: Boolean = true,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val revealPx = with(LocalDensity.current) { CacheDeleteWidth.toPx() }
    var offsetX by remember { mutableFloatStateOf(0f) }
    var animationJob by remember { mutableStateOf<Job?>(null) }

    fun settle(target: Float) {
        animationJob?.cancel()
        val start = offsetX
        animationJob = scope.launch {
            animate(start, target, animationSpec = spring<Float>(stiffness = 380f, dampingRatio = 0.85f)) { value, _ ->
                offsetX = value
            }
        }
    }

    LaunchedEffect(isRevealed, revealPx) {
        settle(if (isRevealed) -revealPx else 0f)
    }
    // 进入批量管理时强制收起，避免露出未收起的删除键。
    LaunchedEffect(enabled) {
        if (!enabled && isRevealed) onRevealChange(false)
    }

    Box(modifier = modifier.clip(RoundedCornerShape(16.dp))) {
        Box(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .width(CacheDeleteWidth)
                .fillMaxHeight()
                .background(CacheDeleteColor)
                .clickable(interactionSource = null, indication = null) {
                    onRevealChange(false)
                    onDelete()
                },
            contentAlignment = Alignment.Center,
        ) {
            Text(text = "删除", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Medium)
        }
        Box(
            modifier = Modifier
                .offset { IntOffset(offsetX.roundToInt(), 0) }
                .pointerInput(revealPx, enabled) {
                    if (!enabled) return@pointerInput
                    detectHorizontalDragGestures(
                        onHorizontalDrag = { change, dragAmount ->
                            change.consume()
                            animationJob?.cancel()
                            offsetX = (offsetX + dragAmount).coerceIn(-revealPx, 0f)
                        },
                        onDragEnd = {
                            val opened = offsetX <= -revealPx * 0.5f
                            settle(if (opened) -revealPx else 0f)
                            onRevealChange(opened)
                        },
                        onDragCancel = {
                            val opened = offsetX <= -revealPx * 0.5f
                            settle(if (opened) -revealPx else 0f)
                            onRevealChange(opened)
                        },
                    )
                },
        ) {
            content()
        }
    }
}
