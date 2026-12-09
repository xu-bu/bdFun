package com.aritxonly.bdfun.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

/**
 * 收藏页列表区左右滑切换二级 tab（之前只有 tab 行本身能滑，列表区滑不动）。
 * - 竖向滚动先由网格自己接管：横向触摸阈值没到之前不抢事件。
 * - 已在第一个 / 最后一个 tab 时不消费，让外层「收藏 / 历史 / 稍后再看」pager 照常滑走。
 * - 拖动时列表轻微跟手，松手超过阈值才切换，否则回弹。
 */
@Composable
internal fun Modifier.librarySubTabSwipe(enabled: Boolean, selected: Int, count: Int, onSelect: (Int) -> Unit): Modifier {
    if (!enabled) return this
    val density = LocalDensity.current
    val threshold = remember(density) { with(density) { 56.dp.toPx() } }
    val follow = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    return this
        .graphicsLayer { translationX = follow.value * 0.35f }
        .pointerInput(selected, count) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                var target = selected
                val start = awaitHorizontalTouchSlopOrCancellation(down.id) { change, over ->
                    target = selected + if (over > 0f) -1 else 1
                    if (target in 0 until count) change.consume()
                } ?: return@awaitEachGesture
                if (target !in 0 until count) return@awaitEachGesture
                var total = start.position.x - down.position.x
                horizontalDrag(start.id) { change ->
                    total += change.positionChange().x
                    change.consume()
                    scope.launch { follow.snapTo(total) }
                }
                // 只认起手方向；拖回来不足阈值就不切。
                val switch = kotlin.math.abs(total) >= threshold && (total > 0f) == (target < selected)
                if (switch) onSelect(target)
                scope.launch { follow.animateTo(0f, spring(stiffness = 700f)) }
            }
        }
}
