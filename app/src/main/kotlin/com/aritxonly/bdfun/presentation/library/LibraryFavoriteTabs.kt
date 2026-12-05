package com.aritxonly.bdfun.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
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
    // 在 tab 行左右滑切换：阈值取 48dp，避免点 tab 时的轻微抖动误切。
    val swipeThreshold = androidx.compose.runtime.remember(density) { with(density) { 48.dp.toPx() } }
    Box(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
        .pointerInput(selected) {
            var total = 0f
            var consumed = false
            detectHorizontalDragGestures(
                onDragStart = { total = 0f; consumed = false },
                onHorizontalDrag = { _, delta ->
                    total += delta
                    if (!consumed && kotlin.math.abs(total) >= swipeThreshold) {
                        consumed = true
                        val next = (selected + if (total > 0) -1 else 1)
                            .coerceIn(0, FAVORITE_SUB_TABS.lastIndex)
                        if (next != selected) onSelect(next)
                    }
                },
            )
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
            .clickable(interactionSource = null, indication = null) {
                if (batchMode) onSelect() else onClick()
            }
            .pointerInput(batchMode) {
                if (!batchMode) detectTapGestures(onLongPress = { onLongClick() })
            },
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
