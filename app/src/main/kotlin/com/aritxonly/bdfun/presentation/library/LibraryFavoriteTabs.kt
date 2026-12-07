package com.aritxonly.bdfun.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.aritxonly.bdfun.core.model.library.FavoriteFolder
import com.aritxonly.bdfun.core.model.pgc.BangumiCard
import com.aritxonly.teak.common.navigation.TeakPagerTabs
import com.aritxonly.teak.common.navigation.TeakTabIndicatorStyle
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.util.Date
import java.util.Locale

/** 收藏页二级 tab：五个标签在窄屏可横滑，选中态与 PC 版一致（粉色文字 + 下划线）。 */
@Composable
internal fun LibraryFavoriteSubTabs(selected: Int, onSelect: (Int) -> Unit) {
    // TeakPagerTabs 等宽排列（下划线位置按统一宽度计算），宽度要容纳最长的标签；
    // 固定 88dp 放不下 7 个字的「我的收藏与订阅」，会折成两行。按实际字号测量，
    // 系统字体放大时也不会折行。
    val measurer = androidx.compose.ui.text.rememberTextMeasurer()
    val density = androidx.compose.ui.platform.LocalDensity.current
    val itemWidth = androidx.compose.runtime.remember(measurer, density) {
        val style = androidx.compose.ui.text.TextStyle(
            fontSize = com.aritxonly.teak.common.navigation.TeakPagerTabDefaults.LabelFontSize,
            fontWeight = androidx.compose.ui.text.font.FontWeight.Medium,
        )
        val widest = FAVORITE_SUB_TABS.maxOf { measurer.measure(it, style, maxLines = 1).size.width }
        maxOf(88.dp, with(density) { widest.toDp() } + 20.dp)
    }
    // 左右滑切换二级 tab：阈值 48dp，超过后立刻消费事件，避免父级 HorizontalPager
    // 同时切走主 tab。用 Initial pass 先于 horizontalScroll / TeakPagerTabs 的 clickable 拿到指针。
    val swipeThreshold = remember(density) { with(density) { 48.dp.toPx() } }
    val scrollState = rememberScrollState()
    LaunchedEffect(selected) {
        // 滑到的 tab 可能超出屏幕，滚到选中项附近，保证下划线可见。
        val offset = with(density) { (itemWidth * selected).toPx() }.toInt()
        scrollState.animateScrollTo(offset.coerceIn(0, scrollState.maxValue))
    }
    Box(modifier = Modifier.fillMaxWidth().horizontalScroll(scrollState)
        .pointerInput(selected) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                var total = 0f
                var switched = false
                var previousX = down.position.x
                do {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                    total += change.position.x - previousX
                    previousX = change.position.x
                    if (!switched && kotlin.math.abs(total) >= swipeThreshold) {
                        switched = true
                        val next = (selected + if (total > 0) -1 else 1)
                            .coerceIn(0, FAVORITE_SUB_TABS.lastIndex)
                        if (next != selected) onSelect(next)
                    }
                    if (switched) change.consume()
                } while (event.changes.any { it.pressed })
            }
        }) {
        TeakPagerTabs(
            options = FAVORITE_SUB_TABS,
            selected = selected,
            onSelect = onSelect,
            itemWidth = itemWidth,
            backdrop = null,
            plain = true,
            transparentBackground = true,
            indicatorStyle = TeakTabIndicatorStyle.Underline,
        )
    }
}

/** 收藏夹 / UGC 订阅合集卡片：封面 + 数量 + 私密或日期信息。 */
@Composable
internal fun LibraryFavoriteFolderCard(folder: FavoriteFolder, onClick: () -> Unit,
    batchMode: Boolean = false, selected: Boolean = false,
    onLongClick: () -> Unit = {}, onSelect: () -> Unit = {}) {
    val colors = MiuixTheme.colorScheme
    val ugc = folder.type == 21
    val locale = LocalLocale.current.platformLocale
    val meta = buildList {
        if (folder.count > 0) add("${folder.count} 个视频")
        if (ugc) add("合集")
        if (folder.privateFolder) add("私密")
        if (!ugc && folder.createdAt > 0L) {
            add(runCatching {
                java.text.SimpleDateFormat("yyyy-MM-dd", locale).format(Date(folder.createdAt * 1000L))
            }.getOrDefault(""))
        }
    }.filter { it.isNotBlank() }.joinToString(" · ")
    val borderColor = if (selected) colors.primary else colors.surfaceContainer
    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(colors.surfaceContainer)
            .border(if (selected) 2.dp else 0.dp, borderColor, RoundedCornerShape(10.dp))
            // clickable 与 detectTapGestures 叠用时后者会消费掉 tap，导致卡片点不进去。
            // 合并成 combinedClickable：普通模式点开合集 / 长按进批量，管理模式点选。
            .combinedClickable(
                interactionSource = null, indication = null,
                onClick = { if (batchMode) onSelect() else onClick() },
                onLongClick = if (batchMode) null else { { onLongClick() } },
            ),
    ) {
        Box(
            modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f).background(colors.surfaceContainerHigh),
        ) {
            if (folder.cover.isNotBlank()) {
                AsyncImage(
                    model = rememberImageRequest(folder.cover),
                    contentDescription = folder.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
        Column(Modifier.padding(horizontal = 7.dp, vertical = 7.dp)) {
            Text(
                text = folder.title,
                color = colors.onBackground,
                fontSize = 12.5.sp,
                lineHeight = 16.5.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.heightIn(min = 33.dp),
            )
            Spacer(Modifier.height(2.dp))
            Box(Modifier.height(16.dp), contentAlignment = Alignment.CenterStart) {
                if (meta.isNotBlank()) {
                    Text(
                        text = meta,
                        color = colors.onBackgroundVariant,
                        fontSize = 10.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

/** 追番/追剧卡片直接复用番剧页组件，保持封面比例和角标一致。 */
@Composable
internal fun LibraryBangumiCard(item: BangumiCard, onClick: () -> Unit) {
    com.aritxonly.bdfun.presentation.pgc.BangumiCardItem(item, onClick)
}
