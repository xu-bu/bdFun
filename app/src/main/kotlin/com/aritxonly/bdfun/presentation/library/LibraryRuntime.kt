package com.aritxonly.bdfun.ui

import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import com.aritxonly.bdfun.core.model.library.FavoriteFolder
import com.aritxonly.bdfun.core.model.library.HistoryItem
import com.aritxonly.bdfun.feature.library.application.*
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

internal class LibraryRuntime(
    val data: LibraryStateHolder, val interaction: LibraryInteractionStateHolder,
    val pager: androidx.compose.foundation.pager.PagerState,
    val chrome: PageChromePresentationState, val presentation: LibraryPresentationStateHolder,
    val scope: kotlinx.coroutines.CoroutineScope, val context: android.content.Context,
    val dependencies: LibraryDependencies, val navigation: LibraryNavigation, val request: LibraryScreenRequest,
) {
    val currentMode get() = request.fixedMode ?: pager.currentPage
    suspend fun loadWatchLater() { data.loadWatchLater(); interaction.resetWatchLaterCount() }
    fun loadMore(mode: Int) {
        when(mode) {
            0 -> scope.launch {
                val fav = data.state.value.favorites
                when {
                    fav.opened != null -> data.loadMoreOpened()
                    fav.subTab == 1 || fav.subTab == 2 -> data.loadMoreFolderList()
                    fav.subTab == 3 || fav.subTab == 4 -> data.loadMoreBangumi()
                    else -> data.loadMoreFolders()
                }
            }
            1 -> scope.launch { data.loadMoreHistory() }
            2 -> interaction.showMoreWatchLater(data.state.value.watchLater.size)
        }
    }
    fun selectMode(target: Int) { interaction.pageChanged(); scope.launch { pager.animateScrollToPage(target) } }
    fun selectFolder(index: Int) { interaction.selectFolder(); scope.launch { data.loadFolder(index) } }
    fun selectSubTab(tab: Int) {
        interaction.selectFolder(); data.selectSubTab(tab); dependencies.recentFolders?.rememberSubTab(tab)
        scope.launch { data.loadSubTab() }
    }
    /** 进入收藏页：先回到上次停留的二级 tab，再并行加载五个 tab。 */
    fun restoreSubTab() { dependencies.recentFolders?.lastSubTab?.let(data::selectSubTab) }
    fun openFolder(folder: FavoriteFolder) {
        interaction.selectFolder()
        dependencies.recentFolders?.markOpened(folder)
        // 订阅合集：从看过的最远一集所在页开始加载，列表打开就停在那一集。
        val furthest = if (folder.type == 21) dependencies.watchRecords?.furthest(folder.id) else null
        data.openFolder(folder, furthest?.let { com.aritxonly.bdfun.core.domain.favoriteSeasonPageOf(it.index) } ?: 1, furthest?.bvid)
        scope.launch { data.loadOpened() }
    }
    fun closeFolder() { data.closeOpened() }
    fun batchAction(key: String) {
        val state = data.state.value
        if (key == CACHE_ALL_ACTION) {
            // 和批量「缓存」一样：入队后从稍后再看移除；不需要先进批量管理。
            cacheWatchLaterBatch(state.watchLater.mapTo(HashSet()) { it.bvid })
            return
        }
        val folderTab = currentMode == 0 && state.favorites.subTab == 2 && state.favorites.opened == null
        if (folderTab) {
            val folders = interaction.folderBatchAction(key, state)
            if (key == "unfavorite" && folders != null) {
                scope.launch { data.unfavoriteSeasons(folders.ids)?.let { context.showToast(it) } }
            }
            return
        }
        val selected = interaction.batchAction(key, currentMode, state) ?: return
        if (key == "cache") {
            cacheWatchLaterBatch(selected.ids)
            return
        }
        scope.launch { data.deleteSelected(selected.mode, selected.ids)?.let { context.showToast(it) } }
    }
    /** 稍后再看批量缓存：选中项批量入队（静默），再从列表移除；移除失败保留卡片。 */
    private fun cacheWatchLaterBatch(ids: Set<String>) {
        val entries = data.state.value.watchLater.filter { it.bvid in ids }
        if (entries.isEmpty()) return
        entries.forEach { enqueueVideoCache(context, scope, it.toVideoItem(), toast = false) }
        context.showToast("已加入缓存 ${entries.size} 个视频")
        scope.launch { data.deleteSelected(2, ids)?.let { context.showToast(it) } }
    }
    /** 收藏页单卡取消收藏：按当前打开/选中的收藏夹移除，失败保留卡片。 */
    fun unfavorite(video: com.aritxonly.bdfun.core.model.video.VideoItem) {
        if (video.aid <= 0L) { context.showToast("无法取消收藏"); return }
        scope.launch {
            data.deleteSelected(0, setOf(video.bvid))?.let { context.showToast(it) }
        }
    }
    /** 稍后再看单卡缓存：入队缓存并从稍后再看移除；移除失败时卡片保留。 */
    fun cacheWatchLater(entry: HistoryItem) {
        val video = entry.toVideoItem()
        enqueueVideoCache(context, scope, video)
        scope.launch {
            data.deleteSelected(2, setOf(entry.bvid))?.let { context.showToast(it) }
        }
    }
    fun transfer(kind: Int, target: FavoriteFolder) {
        val selected = interaction.beginTransfer(kind) ?: return
        scope.launch { data.transferSelected(selected.moving, target, selected.ids)?.let { context.showToast(it) } }
    }
}

@Composable
internal fun rememberLibraryRuntime(
    request: LibraryScreenRequest, navigation: LibraryNavigation, dependencies: LibraryDependencies,
): LibraryRuntime {
    val chrome = LocalPageChromeState.current
    val parent = rememberCoroutineScope()
    val data = remember(dependencies, request.owner, request.loggedIn, request.sessionRevision) { dependencies.createData() }
    val scope = remember(data) { kotlinx.coroutines.CoroutineScope(parent.coroutineContext +
        kotlinx.coroutines.SupervisorJob(parent.coroutineContext[kotlinx.coroutines.Job])) }
    val interaction = remember(data) { dependencies.createInteraction(scope) }
    DisposableEffect(data, interaction) { onDispose { data.close(); interaction.close(); scope.cancel() } }
    val presentation = remember(chrome) { LibraryPresentationStateHolder(chrome) }
    val count = if (request.fixedMode == null) MODES.size else 1
    val pager = rememberPagerState(pageCount = { count })
    return LibraryRuntime(data, interaction, pager, chrome, presentation, scope, LocalContext.current, dependencies, navigation, request)
}
