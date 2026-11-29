package com.aritxonly.bdfun.ui

import com.aritxonly.teak.common.chrome.rememberManualProgress

import com.aritxonly.teak.common.theme.LocalTeakContentColors
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aritxonly.bdfun.core.model.video.VideoPage
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 分 P 不再横滑：折叠态只占一行摘要，点开后是纵向列表。
 * 展开状态按首集 cid 记忆，切到评论再回来不会丢；换成另一个视频则重新折叠。
 */
@Composable
fun VideoPageStrip(
    pages: List<VideoPage>,
    currentCid: Long,
    onSelect: (VideoPage) -> Unit,
) {
    var expanded by remember(pages.firstOrNull()?.cid) { mutableStateOf(false) }
    val currentIndex = pages.indexOfFirst { it.cid == currentCid }.coerceAtLeast(0) + 1
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(LocalTeakContentColors.current.groupedBackground),
    ) {
        VideoPageStripHeader(pages.size, currentIndex, expanded) { expanded = !expanded }
        AnimatedVisibility(
            visible = expanded,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut(),
        ) {
            VideoPageStripList(pages, currentCid, onSelect)
        }
    }
}

@Composable
private fun VideoPageStripHeader(
    count: Int, currentIndex: Int, expanded: Boolean, onToggle: () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(54.dp)
            .clickable(interactionSource = null, indication = null, onClick = onToggle)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "分P · 共 $count 集",
            color = colors.onBackground,
            fontSize = 13.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.weight(1f))
        Text(
            text = "P$currentIndex/$count",
            color = colors.primary,
            fontSize = 12.sp,
        )
        ExpandChevron(expanded)
    }
}

@Composable
private fun VideoPageStripList(
    pages: List<VideoPage>, currentCid: Long, onSelect: (VideoPage) -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxWidth().heightIn(max = 360.dp),
        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        itemsIndexed(pages, key = { _, page -> page.cid }) { index, page ->
            VideoPageStripRow(index + 1, page, page.cid == currentCid, onSelect)
        }
    }
}

@Composable
private fun VideoPageStripRow(
    index: Int, page: VideoPage, active: Boolean, onSelect: (VideoPage) -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(if (active) colors.primary.copy(alpha = 0.14f) else LocalTeakContentColors.current.background)
            .clickable(interactionSource = null, indication = null) { onSelect(page) }
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "P$index",
            color = if (active) colors.primary else colors.onBackground,
            fontSize = 12.sp,
            modifier = Modifier.width(34.dp),
        )
        Text(
            text = page.part.ifBlank { "第 $index 集" },
            color = if (active) colors.primary else colors.onBackground,
            fontSize = 13.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * 播放器下方内容按从上到下依次浮出。
 * 用户反馈原来上浮拖沓：这里把错开间隔和单段时长都砍半
 * （60ms / 120ms → 30ms / 60ms），保留层次但整体更快。
 */
@Composable
fun rememberStaggerProgress(ready: Boolean, order: Int): Float {
    var target by remember { mutableStateOf(0f) }
    LaunchedEffect(ready, order) {
        if (!ready) {
            target = 0f
        } else {
            kotlinx.coroutines.delay(order * 30L)
            target = 1f
        }
    }
    return rememberManualProgress(target, 60f)
}

@Composable
internal fun StaggerLine(
    ready: Boolean,
    order: Int,
    content: @Composable () -> Unit,
) {
    val progress = rememberStaggerProgress(ready, order)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer {
                alpha = progress
                translationY = (1f - progress) * 10.dp.toPx()
            },
    ) {
        content()
    }
}
