package com.aritxonly.bdfun.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.aritxonly.bdfun.feature.library.application.*
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

@Composable
internal fun LibraryEffects(runtime: LibraryRuntime) {
    val interaction by androidx.compose.runtime.key(runtime.interaction) { runtime.interaction.state.collectAsState() }
    val libraryState by runtime.data.state.collectAsState()
    val chrome = runtime.chrome
    val ui = runtime.presentation
    LaunchedEffect(runtime.interaction, runtime.pager.currentPage) { runtime.interaction.pageChanged() }
    BackHandler {
        if (runtime.currentMode == 0 && libraryState.favorites.opened != null) {
            runtime.closeFolder()
        } else if (runtime.interaction.back()) runtime.navigation.onBack()
    }
    LaunchedEffect(chrome.scrollTopRequest) {
        val tick = chrome.scrollTopRequest
        if (tick != ui.consumedScrollTop) { ui.consumedScrollTop = tick; if (tick > 0) ui.scrollTopTick = tick }
    }
    LaunchedEffect(chrome.batchRequest) {
        val tick = chrome.batchRequest
        if (tick != ui.consumedBatch) { ui.consumedBatch = tick; if (tick > 0) runtime.interaction.toggleBatch() }
    }
    LaunchedEffect(chrome.searchRequest) {
        val tick = chrome.searchRequest
        if (tick != ui.consumedSearch) { ui.consumedSearch = tick; if (tick > 0) runtime.interaction.toggleSearch() }
    }
    val folderTab = libraryState.favorites.subTab == 2 &&
        libraryState.favorites.opened == null
    LaunchedEffect(interaction.batchMode, interaction.selected.size, interaction.folderSelected.size,
        runtime.currentMode, folderTab) {
        chrome.batchVisible = interaction.batchMode
        chrome.batchCount = if (folderTab) interaction.folderSelected.size else interaction.selected.size
        chrome.batchCanTransfer = runtime.currentMode == 0
        chrome.batchCanCache = runtime.currentMode == 2
        // 「我的收藏与订阅」tab 且未进入某个合集时，批量操作针对合集卡片本身。
        chrome.batchCanUnfavoriteFolder = runtime.currentMode == 0 && folderTab
    }
    DisposableEffect(chrome) { onDispose { chrome.clearBatch() } }
    LaunchedEffect(runtime.data, runtime.request.loggedIn, runtime.request.fixedMode) {
        if (!runtime.request.loggedIn) return@LaunchedEffect
        when(runtime.request.fixedMode) {
            0 -> { runtime.restoreSubTab(); launch { runtime.data.loadAllFavorites() } }
            1 -> launch { runtime.data.loadHistory() }
            2 -> launch { runtime.loadWatchLater() }
            else -> { runtime.restoreSubTab(); launch { runtime.data.loadAllFavorites() }; launch { runtime.data.loadHistory() }; launch { runtime.loadWatchLater() } }
        }
    }
    // 订阅合集已加载的单集登记到观看记录：在这里看过的集，会推进该合集「看过的最远一集」。
    val watchRecords = runtime.dependencies.watchRecords
    LaunchedEffect(runtime.data, watchRecords) {
        if (watchRecords == null) return@LaunchedEffect
        runtime.data.state.map { it.favorites.opened }.distinctUntilChanged().collect { opened ->
            if (opened == null || opened.folder.type != 21 || opened.videos.isEmpty()) return@collect
            watchRecords.locate(opened.folder.id, opened.videos.map { it.bvid },
                (opened.firstPage - 1) * com.aritxonly.bdfun.core.domain.FAVORITE_SEASON_PAGE_SIZE)
        }
    }
    LaunchedEffect(chrome.batchActionRequest) {
        val tick = chrome.batchActionRequest
        if (tick != ui.consumedBatchAction) { ui.consumedBatchAction = tick; runtime.batchAction(chrome.batchActionKey) }
    }
}
