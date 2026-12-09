package com.aritxonly.bdfun.feature.library.application

import com.aritxonly.bdfun.core.common.*
import com.aritxonly.bdfun.core.domain.LibraryRepository
import com.aritxonly.bdfun.core.model.library.*
import com.aritxonly.bdfun.core.model.pgc.BangumiCard
import com.aritxonly.bdfun.core.model.video.VideoItem
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.supervisorScope

/** 收藏夹切换使用版本号隔离，分页保留接口的原始游标与去重行为。
 * 状态模型见 [FavoriteUiState] / [LibraryStates.kt]。 */
internal class LibraryStateHolder(
    private val repository: LibraryRepository, private val currentOwner: () -> Boolean = { true },
    /** 取消订阅 UGC 合集；未注入时合集卡片不进入管理模式。 */
    private val setSeasonFav: suspend (Long, Boolean) -> Outcome<Unit> = { _, _ -> Outcome.Failure(com.aritxonly.bdfun.core.common.AppError.Unknown("取消订阅不可用")) },
) {
    private val mutable = MutableStateFlow(LibraryUiState())
    val state = mutable.asStateFlow()
    private var closed = false
    val isActive get() = !closed && currentOwner()
    fun close() {
        if (closed) return
        closed = true
        mutable.update { it.copy(busy = false, loading = it.loading.mapValues { false },
            favorites = it.favorites.copy(loadingMore = false, sub = it.favorites.sub.copy(
                status = it.favorites.sub.status.mapValues { (_, status) -> status.copy(loading = false) })),
            history = it.history.copy(loadingMore = false)) }
    }
    private suspend fun <T> request(action: suspend () -> Outcome<T>): Outcome<T> {
        if (!isActive) throw CancellationException("媒体库页面已关闭")
        val result = action()
        currentCoroutineContext().ensureActive()
        if (!isActive) throw CancellationException("媒体库页面已关闭")
        return result
    }
    private fun loading(tab: Int, value: Boolean) = mutable.update { if (!isActive) it else it.copy(loading = it.loading + (tab to value)) }
    private fun error(tab: Int, value: String?) = mutable.update { if (!isActive) it else it.copy(errors = it.errors + (tab to value)) }

    // ---- 收藏页：默认夹 / 我创建的 / 收藏与订阅 / 追番 / 追剧，每个二级 tab 有自己的加载状态 ----

    private fun updateSlot(slot: Int, transform: (FavoriteSlotStatus) -> FavoriteSlotStatus) = mutable.update {
        if (!isActive) it else it.copy(favorites = it.favorites.copy(sub = it.favorites.sub.copy(
            status = it.favorites.sub.status + (slot to transform(it.favorites.status(slot))))))
    }
    /** 开始该 tab 的一次首屏加载：版本号 +1、显示加载中、清掉旧错误；返回本次版本号。 */
    private fun beginSlot(slot: Int): Int {
        var revision = 0
        updateSlot(slot) { revision = it.revision + 1; FavoriteSlotStatus(loading = true, revision = revision) }
        return revision
    }
    /** 只改仍属于本次加载的状态：迟到的旧加载不能关掉新加载的「加载中」，也不能写入旧错误。 */
    private fun endSlot(slot: Int, revision: Int) = updateSlot(slot) { if (it.revision == revision) it.copy(loading = false) else it }
    private fun failSlot(slot: Int, revision: Int, message: String) =
        updateSlot(slot) { if (it.revision == revision) it.copy(error = message) else it }
    private fun updateSub(slot: Int, revision: Int, transform: (FavoriteUiState) -> FavoriteUiState) = mutable.update {
        if (isActive && it.favorites.status(slot).revision == revision) it.copy(favorites = transform(it.favorites)) else it
    }

    /** 进入收藏页：五个二级 tab 同时加载，各自成功或失败，一个失败不会拖累其它。 */
    suspend fun loadAllFavorites() = supervisorScope {
        for (slot in 0..4) launch { loadSlot(slot) }
    }

    /** 切到某个 tab：已加载好就直接显示；还没加载过或上次出错才（重新）加载。 */
    suspend fun loadSubTab() {
        val favorites = mutable.value.favorites
        val slot = favorites.subTab
        val status = favorites.status(slot)
        if (status.loading || (favorites.slotReady(slot) && status.error == null)) return
        loadSlot(slot)
    }

    private suspend fun loadSlot(slot: Int) =
        when (slot) { 0 -> loadFavorites(); 1, 2 -> loadFolderList(slot); 3, 4 -> loadBangumi(slot - 2); else -> Unit }

    suspend fun loadFavorites() {
        if (!isActive || mutable.value.busy) return
        val slotRevision = beginSlot(0)
        try {
            when (val result = request { repository.folders() }) {
                is Outcome.Success -> {
                    // 默认夹按服务端 ID 识别，不依赖名称或列表顺序；识别失败退回首项。
                    val defaultId = when (val id = request { repository.defaultFolderId() }) {
                        is Outcome.Success -> id.value
                        is Outcome.Failure -> 0L
                    }
                    val index = if (defaultId > 0L) result.value.indexOfFirst { it.id == defaultId } else -1
                    val selected = if (index >= 0) index else 0
                    mutable.update { it.copy(favorites = it.favorites.copy(folders = result.value, index = selected,
                        sub = it.favorites.sub.copy(defaultFolderId = defaultId))) }
                    if (result.value.isEmpty()) failSlot(0, slotRevision, "还没有收藏夹") else loadFolder(selected)
                }
                is Outcome.Failure -> failSlot(0, slotRevision, result.error.messageOr("收藏夹加载失败"))
            }
        } finally { endSlot(0, slotRevision) }
    }

    suspend fun loadFolder(index: Int) {
        if (!isActive || mutable.value.busy) return
        val initial = mutable.value.favorites
        val folder = initial.folders.getOrNull(index) ?: return
        val revision = initial.revision + 1
        mutable.update { it.copy(favorites = it.favorites.copy(
            index = index, revision = revision, loadingMore = false)) }
        val slotRevision = beginSlot(0)
        try {
            when (val result = request { repository.videos(folder.id, 1) }) {
                is Outcome.Success -> updateFavorite(revision) { it.copy(videos = result.value.first,
                    page = 1, hasMore = result.value.second, ready = true) }
                is Outcome.Failure -> if (mutable.value.favorites.revision == revision) {
                    failSlot(0, slotRevision, result.error.messageOr("收藏夹加载失败"))
                    updateFavorite(revision) { it.copy(videos = emptyList(), page = 1, hasMore = false, ready = true) }
                }
            }
        } finally { endSlot(0, slotRevision) }
    }

    suspend fun loadMoreFolders() {
        val initial = mutable.value.favorites
        if (!isActive || !initial.hasMore || initial.loadingMore || initial.status(0).loading || mutable.value.busy) return
        val folder = initial.folders.getOrNull(initial.index) ?: return
        updateFavorite(initial.revision) { it.copy(loadingMore = true) }
        try {
            when (val result = request { repository.videos(folder.id, initial.page + 1) }) {
                is Outcome.Success -> updateFavorite(initial.revision) { it.copy(
                    videos = (it.videos + result.value.first).distinctBy { video -> video.bvid },
                    page = initial.page + 1, hasMore = result.value.second,
                ) }
                is Outcome.Failure -> if (mutable.value.favorites.revision == initial.revision)
                    updateSlot(0) { it.copy(error = result.error.messageOr("收藏夹加载失败")) }
            }
        } finally { updateFavorite(initial.revision) { it.copy(loadingMore = false) } }
    }

    fun selectSubTab(tab: Int) {
        if (tab !in 0..4 || !isActive) return
        val current = mutable.value.favorites
        if (current.subTab == tab && current.opened == null) return
        mutable.update { it.copy(favorites = it.favorites.copy(sub = it.favorites.sub.copy(tab = tab, opened = null))) }
    }

    private suspend fun loadFolderList(kind: Int) {
        if (!isActive || mutable.value.busy) return
        val revision = beginSlot(kind)
        try {
            val defaultId = mutable.value.favorites.defaultFolderId.takeIf { it > 0L }
                ?: (request { repository.defaultFolderId() } as? Outcome.Success)?.value ?: 0L
            when (val result = request { if (kind == 1) repository.createdFolders(1) else repository.collectedFolders(1) }) {
                is Outcome.Success -> updateSub(kind, revision) { state ->
                    val folders = if (kind == 1) result.value.first.filter { it.id != defaultId } else result.value.first
                    val page = FolderListState(folders, 1, result.value.second, true, revision)
                    val sub = if (kind == 1) state.sub.copy(created = page, defaultFolderId = defaultId)
                    else state.sub.copy(collected = page)
                    state.copy(sub = sub)
                }
                is Outcome.Failure -> failSlot(kind, revision, result.error.messageOr("收藏夹加载失败"))
            }
        } finally { endSlot(kind, revision) }
    }

    /** 「加载更多」只看本 tab：本 tab 首屏还在加载或数据已被新一轮加载替换时跳过，不动版本号。 */
    private fun canLoadMore(slot: Int, ready: Boolean, hasMore: Boolean, revision: Int): Boolean {
        val status = mutable.value.favorites.status(slot)
        return isActive && ready && hasMore && !status.loading && status.revision == revision && !mutable.value.busy
    }

    suspend fun loadMoreFolderList() {
        val state = mutable.value.favorites
        val kind = when (state.subTab) { 1 -> 1; 2 -> 2; else -> return }
        val page = if (kind == 1) state.created else state.collected
        if (!canLoadMore(kind, page.ready, page.hasMore, page.revision)) return
        updateSlot(kind) { it.copy(loading = true) }
        try {
            when (val result = request {
                if (kind == 1) repository.createdFolders(page.page + 1) else repository.collectedFolders(page.page + 1)
            }) {
                is Outcome.Success -> updateSub(kind, page.revision) { fav ->
                    val old = if (kind == 1) fav.created else fav.collected
                    val merged = old.copy(folders = (old.folders + result.value.first).distinctBy { it.id },
                        page = page.page + 1, hasMore = result.value.second)
                    val sub = if (kind == 1) fav.sub.copy(created = merged) else fav.sub.copy(collected = merged)
                    fav.copy(sub = sub)
                }
                is Outcome.Failure -> failSlot(kind, page.revision, result.error.messageOr("加载更多失败"))
            }
        } finally { endSlot(kind, page.revision) }
    }

    private suspend fun loadBangumi(type: Int) {
        if (!isActive || mutable.value.busy) return
        val slot = type + 2
        val revision = beginSlot(slot)
        try {
            when (val result = request { repository.bangumi(1, type) }) {
                is Outcome.Success -> updateSub(slot, revision) { state ->
                    val bangumi = state.bangumi + (type to
                        BangumiListState(result.value.first, 1, result.value.second, true, revision))
                    state.copy(sub = state.sub.copy(bangumi = bangumi))
                }
                is Outcome.Failure -> failSlot(slot, revision, result.error.messageOr("加载失败"))
            }
        } finally { endSlot(slot, revision) }
    }

    suspend fun loadMoreBangumi() {
        val fav = mutable.value.favorites
        val type = when (fav.subTab) { 3 -> 1; 4 -> 2; else -> return }
        val slot = type + 2
        val page = fav.bangumi[type] ?: return
        if (!canLoadMore(slot, page.ready, page.hasMore, page.revision)) return
        updateSlot(slot) { it.copy(loading = true) }
        try {
            when (val result = request { repository.bangumi(page.page + 1, type) }) {
                is Outcome.Success -> updateSub(slot, page.revision) { state ->
                    val old = state.bangumi[type] ?: page
                    val updated = old.copy(
                        items = (old.items + result.value.first).distinctBy { it.seasonId },
                        page = page.page + 1, hasMore = result.value.second)
                    state.copy(sub = state.sub.copy(bangumi = state.bangumi + (type to updated)))
                }
                is Outcome.Failure -> failSlot(slot, page.revision, result.error.messageOr("加载更多失败"))
            }
        } finally { endSlot(slot, page.revision) }
    }

    // 打开的单个收藏夹 / 合集：分页细节见 OpenedFolderPaging（可从中间页开始并向上补页）。
    private val openedPaging = OpenedFolderPaging(repository, object : OpenedFolderPaging.Host {
        override val isActive get() = this@LibraryStateHolder.isActive
        override val current get() = mutable.value
        override fun update(transform: (LibraryUiState) -> LibraryUiState) = mutable.update(transform)
        override suspend fun <T> request(action: suspend () -> Outcome<T>) = this@LibraryStateHolder.request(action)
        override fun status(transform: (FavoriteSlotStatus) -> FavoriteSlotStatus) = updateSlot(FAVORITE_OPENED_SLOT, transform)
    })
    fun openFolder(folder: FavoriteFolder, startPage: Int = 1, jumpTo: String? = null) =
        openedPaging.open(folder, startPage, jumpTo)
    fun closeOpened() = openedPaging.close()
    fun consumeOpenedJump() = openedPaging.consumeJump()
    suspend fun loadOpened() = openedPaging.load()
    suspend fun loadMoreOpened() = openedPaging.loadMore()
    suspend fun loadPreviousOpened() = openedPaging.loadPrevious()

    suspend fun loadHistory() {
        if (!isActive || mutable.value.loading[1] == true || mutable.value.busy) return
        val revision = mutable.value.history.revision + 1
        mutable.update { it.copy(history = it.history.copy(revision = revision, loadingMore = false)) }
        loading(1, true); error(1, null)
        try {
            when (val result = request { repository.history(0, 0, "") }) {
                is Outcome.Success -> {
                    val page = result.value
                    val entries = enrich(page.items)
                    updateHistory(revision) { it.copy(entries = entries, max = page.max, viewAt = page.viewAt,
                        business = page.business, hasMore = entries.isNotEmpty()) }
                }
                is Outcome.Failure -> error(1, result.error.messageOr("历史记录加载失败"))
            }
        } finally { if (mutable.value.history.revision == revision) loading(1, false) }
    }

    suspend fun loadMoreHistory() {
        val initial = mutable.value.history
        if (!isActive || !initial.hasMore || initial.loadingMore || mutable.value.loading[1] == true || mutable.value.busy) return
        updateHistory(initial.revision) { it.copy(loadingMore = true) }
        try {
            when (val result = request { repository.history(initial.max, initial.viewAt, initial.business) }) {
                is Outcome.Success -> {
                    val page = result.value
                    val enriched = enrich(page.items)
                    updateHistory(initial.revision) {
                        val existing = it.entries.mapTo(HashSet()) { entry -> entry.bvid }
                        val added = enriched.filter { entry -> existing.add(entry.bvid) }
                        it.copy(entries = it.entries + added, max = page.max, viewAt = page.viewAt,
                            business = page.business, hasMore = added.isNotEmpty())
                    }
                }
                is Outcome.Failure -> if (mutable.value.history.revision == initial.revision)
                    error(1, result.error.messageOr("历史记录加载失败"))
            }
        } finally { updateHistory(initial.revision) { it.copy(loadingMore = false) } }
    }

    suspend fun loadWatchLater() {
        if (!isActive || mutable.value.loading[2] == true || mutable.value.busy) return
        loading(2, true); error(2, null)
        try {
            when (val result = request { repository.watchLater() }) {
                is Outcome.Success -> mutable.update { it.copy(watchLater = result.value) }
                is Outcome.Failure -> error(2, result.error.messageOr("稍后再看加载失败"))
            }
        } finally { loading(2, false) }
    }

    private suspend fun enrich(items: List<HistoryItem>): List<HistoryItem> = if (items.isEmpty()) items else
        when (val result = request { repository.enrich(items) }) {
            is Outcome.Success -> result.value
            is Outcome.Failure -> items
        }

    private fun updateFavorite(revision: Int, transform: (FavoriteUiState) -> FavoriteUiState) = mutable.update {
        if (isActive && it.favorites.revision == revision) it.copy(
            favorites = transform(it.favorites),
        ) else it
    }
    private fun updateHistory(revision: Int, transform: (HistoryUiState) -> HistoryUiState) = mutable.update {
        if (isActive && it.history.revision == revision) it.copy(history = transform(it.history)) else it
    }

    suspend fun deleteSelected(mode: Int, ids: Set<String>): String? {
        if (!isActive || ids.isEmpty() || mutable.value.busy || mutable.value.loadingOf(mode)) return null
        mutable.update { it.copy(busy = true) }
        try {
            val snapshot = mutable.value
            val successful = mutableSetOf<String>()
            val targets = when (mode) {
                0 -> snapshot.favorites.videos.filter { it.bvid in ids }.map { it.bvid to it.aid }
                1 -> snapshot.history.entries.filter { it.bvid in ids }.map { it.bvid to it.aid }
                else -> snapshot.watchLater.filter { it.bvid in ids }.map { it.bvid to it.aid }
            }
            val folder = snapshot.favorites.opened?.folder
                ?: snapshot.favorites.folders.getOrNull(snapshot.favorites.index)
            for ((bvid, aid) in targets) {
                val result = when {
                    aid <= 0 -> null
                    mode == 0 && folder != null -> request { repository.removeFavorite(aid, folder.id) }
                    mode == 1 -> request { repository.deleteHistory(aid) }
                    mode == 2 -> request { repository.deleteWatchLater(aid) }
                    else -> null
                }
                if (result is Outcome.Success && result.value) {
                    successful += bvid
                    remove(mode, setOf(bvid))
                }
            }
            return if (successful.size == ids.size) "已删除 ${ids.size} 项" else "部分删除失败，请重试"
        } finally { mutable.update { it.copy(busy = false) } }
    }

    suspend fun transferSelected(moving: Boolean, target: FavoriteFolder, ids: Set<String>): String? {
        if (!isActive || ids.isEmpty() || mutable.value.busy || mutable.value.loadingOf(0)) return null
        val snapshot = mutable.value.favorites
        val source = snapshot.opened?.folder ?: snapshot.folders.getOrNull(snapshot.index) ?: return null
        // 移动到原收藏夹不应把刚添加成功的视频再删除。
        if (moving && target.id == source.id) return "已在「${target.title}」中"
        mutable.update { it.copy(busy = true) }
        var allOk = true
        try {
            for (video in snapshot.videos.filter { it.bvid in ids }) {
                val added = request { repository.addFavorite(video.aid, target.id) }
                if (added !is Outcome.Success || !added.value) { allOk = false; continue }
                if (moving) {
                    val removed = request { repository.removeFavorite(video.aid, source.id) }
                    if (removed is Outcome.Success && removed.value) remove(0, setOf(video.bvid)) else allOk = false
                }
            }
            return if (!allOk) "部分操作失败，请重试" else if (moving) "已移动到「${target.title}」" else "已复制到「${target.title}」"
        } finally { mutable.update { it.copy(busy = false) } }
    }

    /** 批量取消订阅合集：成功后从「我的收藏与订阅」列表移除；失败保留卡片。 */
    suspend fun unfavoriteSeasons(ids: Set<Long>): String? {
        if (!isActive || ids.isEmpty() || mutable.value.busy) return null
        mutable.update { it.copy(busy = true) }
        try {
            val successful = mutableSetOf<Long>()
            for (id in ids) {
                if (request { setSeasonFav(id, false) } is Outcome.Success) successful += id
            }
            if (successful.isNotEmpty()) mutable.update {
                if (!isActive) it else it.copy(favorites = it.favorites.copy(
                    sub = it.favorites.sub.copy(collected = it.favorites.sub.collected.copy(
                        folders = it.favorites.sub.collected.folders.filterNot { folder -> folder.id in successful }))))
            }
            return if (successful.size == ids.size) "已取消订阅 ${ids.size} 个合集" else "部分取消失败，请重试"
        } finally { mutable.update { it.copy(busy = false) } }
    }

    private fun remove(mode: Int, ids: Set<String>) = mutable.update { if (!isActive) it else when (mode) {
        0 -> it.copy(
            favorites = it.favorites.copy(
                videos = it.favorites.videos.filterNot { video -> video.bvid in ids },
                sub = it.favorites.sub.copy(opened = it.favorites.opened?.let { opened -> opened.copy(
                    videos = opened.videos.filterNot { video -> video.bvid in ids }) }),
            ),
        )
        1 -> it.copy(history = it.history.copy(entries = it.history.entries.filterNot { entry -> entry.bvid in ids }))
        else -> it.copy(watchLater = it.watchLater.filterNot { entry -> entry.bvid in ids })
    } }
}
