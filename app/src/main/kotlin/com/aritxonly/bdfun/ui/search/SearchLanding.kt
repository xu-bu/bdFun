package com.aritxonly.bdfun.ui

import com.aritxonly.teak.common.theme.TeakUiStyle

import com.aritxonly.teak.common.chrome.TeakScrollContainer
import com.aritxonly.teak.common.chrome.TrackTeakPageScroll
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.material3.Text
import com.aritxonly.teak.common.icons.AppGlyph
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Copy
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun SearchLanding(
    history: List<String>,
    hot: List<String>,
    query: String,
    suggestions: List<String>,
    onPickKeyword: (String) -> Unit,
    onClearHistory: () -> Unit,
    onOpenClipboardLink: () -> Unit,
) {
    val colors = MiuixTheme.colorScheme

    val listState = rememberLazyListState()
    TrackTeakPageScroll(listState)
    TeakScrollContainer(listState, Modifier.fillMaxSize()) {
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = TeakUiStyle.design.contentInset(16.dp),
            top = 14.dp,
            end = TeakUiStyle.design.contentInset(16.dp),
            bottom = 32.dp,
        ),
    ) {
        if (query.isNotBlank()) {
            searchSuggestionItems(suggestions, colors, onPickKeyword)
            return@LazyColumn
        }
        item(key = "paste-link") {
            PasteVideoLinkRow(onClick = onOpenClipboardLink)
        }
        searchHistoryItems(history, colors, onPickKeyword, onClearHistory)
        searchHotItems(hot, colors, onPickKeyword)

    }
    }
}

/** 微信等外部 App 禁止第三方深链；用户复制链接后可从这里主动交给 bdFun 打开。 */
@Composable
private fun PasteVideoLinkRow(onClick: () -> Unit) {
    val colors = MiuixTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(TeakUiStyle.design.cardShape(RoundedCornerShape(18.dp)))
            .background(colors.surfaceContainer)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AppGlyph(MiuixIcons.Copy, colors.onBackgroundVariant, size = 16.dp)
        Spacer(Modifier.width(10.dp))
        Text(
            text = "打开剪贴板里的视频链接",
            color = colors.onBackground,
            fontSize = 13.5.sp,
            maxLines = 1,
        )
    }
}
