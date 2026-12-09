package com.aritxonly.bdfun.feature.library.application

import com.aritxonly.bdfun.core.common.*
import com.aritxonly.bdfun.core.domain.LibraryRepository
import com.aritxonly.bdfun.core.model.library.*
import com.aritxonly.bdfun.core.model.pgc.BangumiCard
import com.aritxonly.bdfun.core.model.video.VideoItem
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test

class LibraryStateHolderTest {
    private fun video(id: Long) = VideoItem("BV$id", id, "标题", "", "UP", "", 1, 0, 0, 1, 0)
    private fun history(id: Long) = HistoryItem("BV$id", "标题", "", "UP", 0, 0, 10, aid = id)
    private class Fake : LibraryRepository {
        var videos = emptyList<VideoItem>()
        var history = HistoryPage(emptyList(), 0, 0, "", false)
        var later = emptyList<HistoryItem>()
        var success = true
        var defaultId = 1L
        var created = emptyList<FavoriteFolder>()
        var collected = emptyList<FavoriteFolder>()
        var season = emptyList<VideoItem>()
        /** 按页返回合集（模拟 900 集的分页）；为空时沿用 [season]。 */
        var seasonPages: Map<Int, List<VideoItem>>? = null
        val seasonRequests = mutableListOf<Int>()
        var bangumiCards = emptyList<BangumiCard>()
        val removed = mutableListOf<Pair<Long, Long>>()
        val watchLaterRemoved = mutableListOf<Long>()
        val added = mutableListOf<Pair<Long, Long>>()
        var requestedCursor: Triple<Long, Long, String>? = null
        var loadingVideo: (suspend (Long) -> Unit)? = null
        override suspend fun folders() = Outcome.Success(listOf(FavoriteFolder(1, "原夹", 2, ""), FavoriteFolder(2, "目标夹", 2, "")))
        override suspend fun videos(folderId: Long, page: Int): Outcome<Pair<List<VideoItem>, Boolean>> {
            loadingVideo?.invoke(folderId)
            return Outcome.Success(videos to (page == 1))
        }
        override suspend fun defaultFolderId() = Outcome.Success(defaultId)
        var createdCalls = 0
        var bangumiFails = false
        override suspend fun createdFolders(page: Int): Outcome<Pair<List<FavoriteFolder>, Boolean>> {
            createdCalls++; return Outcome.Success(created to false)
        }
        override suspend fun collectedFolders(page: Int) = Outcome.Success(collected to false)
        override suspend fun seasonVideos(seasonId: Long, page: Int): Outcome<Pair<List<VideoItem>, Boolean>> {
            seasonRequests += page
            val pages = seasonPages ?: return Outcome.Success(season to false)
            return Outcome.Success(pages[page].orEmpty() to (page < pages.keys.max()))
        }
        override suspend fun bangumi(page: Int, type: Int): Outcome<Pair<List<BangumiCard>, Boolean>> =
            if (bangumiFails) Outcome.Failure(AppError.Network("追番挂了")) else Outcome.Success(bangumiCards to false)
        override suspend fun history(max: Long, viewAt: Long, business: String): Outcome<HistoryPage> {
            requestedCursor = Triple(max, viewAt, business); return Outcome.Success(history)
        }
        override suspend fun enrich(items: List<HistoryItem>) = Outcome.Failure(AppError.Network("offline"))
        override suspend fun watchLater() = Outcome.Success(later)
        override suspend fun removeFavorite(aid: Long, folderId: Long): Outcome<Boolean> {
            removed += aid to folderId; return Outcome.Success(success)
        }
        override suspend fun addFavorite(aid: Long, folderId: Long): Outcome<Boolean> {
            added += aid to folderId; return Outcome.Success(success)
        }
        override suspend fun deleteHistory(aid: Long) = Outcome.Success(success)
        override suspend fun deleteWatchLater(aid: Long): Outcome<Boolean> {
            watchLaterRemoved += aid; return Outcome.Success(success)
        }
    }

    @Test fun failedDeletesStayVisibleAcrossAllThreeTabs() = runBlocking {
        val source = Fake(); source.videos = listOf(video(1)); source.later = listOf(history(1))
        source.history = HistoryPage(source.later, 10, 20, "archive", true)
        val holder = LibraryStateHolder(source)
        holder.loadFavorites(); holder.loadHistory(); holder.loadWatchLater(); source.success = false
        for (tab in 0..2) assertEquals("部分删除失败，请重试", holder.deleteSelected(tab, setOf("BV1")))
        assertEquals(1, holder.state.value.favorites.videos.size)
        assertEquals(1, holder.state.value.history.entries.size)
        assertEquals(1, holder.state.value.watchLater.size)
        assertFalse(holder.state.value.busy)
    }

    @Test fun successfulDeleteRemovesOnlySelectedItem() = runBlocking {
        val source = Fake(); source.videos = listOf(video(1), video(2))
        val holder = LibraryStateHolder(source); holder.loadFavorites()
        assertEquals("已删除 1 项", holder.deleteSelected(0, setOf("BV1")))
        assertEquals(listOf("BV2"), holder.state.value.favorites.videos.map { it.bvid })
        assertEquals(listOf(1L to 1L), source.removed)
    }

    @Test fun cacheWatchLaterRemovesFromWatchLaterNotHistory() = runBlocking {
        // 稍后再看单卡缓存后调用 deleteSelected(2, bvid)：按 aid 删稍后再看，历史与收藏不能受影响。
        val source = Fake()
        source.later = listOf(history(1), history(2))
        source.history = HistoryPage(listOf(history(1)), 10, 20, "archive", true)
        source.videos = listOf(video(1))
        val holder = LibraryStateHolder(source)
        holder.loadWatchLater(); holder.loadHistory(); holder.loadFavorites()
        assertEquals("已删除 1 项", holder.deleteSelected(2, setOf("BV1")))
        assertEquals(listOf(1L), source.watchLaterRemoved)
        assertEquals(listOf("BV2"), holder.state.value.watchLater.map { it.bvid })
        assertEquals(1, holder.state.value.history.entries.size)
        assertEquals(1, holder.state.value.favorites.videos.size)
    }

    @Test fun unfavoriteInsideOpenedFolderUsesOpenedFolderId() = runBlocking {
        val source = Fake(); source.videos = listOf(video(1))
        val holder = LibraryStateHolder(source); holder.loadFavorites()
        holder.openFolder(FavoriteFolder(9, "打开的夹", 1, ""))
        holder.loadOpened()
        assertEquals("已删除 1 项", holder.deleteSelected(0, setOf("BV1")))
        assertEquals(listOf(1L to 9L), source.removed)
        assertTrue(holder.state.value.favorites.opened!!.videos.isEmpty())
    }

    @Test fun failedMoveKeepsSourceAndNeverDeletesAfterFailedAdd() = runBlocking {
        val source = Fake(); source.videos = listOf(video(1))
        val holder = LibraryStateHolder(source); holder.loadFavorites(); source.success = false
        holder.transferSelected(true, FavoriteFolder(2, "目标夹", 0, ""), setOf("BV1"))
        assertTrue(source.removed.isEmpty())
        assertEquals(1, holder.state.value.favorites.videos.size)
    }

    @Test fun moveIntoSameFolderCannotDeleteSource() = runBlocking {
        val source = Fake(); source.videos = listOf(video(1))
        val holder = LibraryStateHolder(source); holder.loadFavorites()
        assertEquals("已在「原夹」中", holder.transferSelected(true, FavoriteFolder(1, "原夹", 1, ""), setOf("BV1")))
        assertTrue(source.added.isEmpty()); assertTrue(source.removed.isEmpty())
        assertEquals(1, holder.state.value.favorites.videos.size)
    }

    @Test fun historyKeepsAllCursorFieldsAndStopsOnDuplicatePage() = runBlocking {
        val source = Fake(); source.history = HistoryPage(listOf(history(1)), 10, 20, "archive", true)
        val holder = LibraryStateHolder(source); holder.loadHistory(); holder.loadMoreHistory()
        assertEquals(Triple(10L, 20L, "archive"), source.requestedCursor)
        assertFalse(holder.state.value.history.hasMore)
        assertEquals(1, holder.state.value.history.entries.size)
    }

    @Test fun staleFolderResponseCannotReplaceNewSelection() = runBlocking {
        val source = Fake(); source.videos = listOf(video(1))
        val holder = LibraryStateHolder(source); holder.loadFavorites()
        val gate = CompletableDeferred<Unit>()
        source.loadingVideo = { if (it == 1L) gate.await() }
        val old = launch(start = CoroutineStart.UNDISPATCHED) { holder.loadFolder(0) }
        source.videos = listOf(video(2)); holder.loadFolder(1)
        source.videos = listOf(video(1)); gate.complete(Unit); old.join()
        assertEquals(1, holder.state.value.favorites.index)
        assertEquals(listOf("BV2"), holder.state.value.favorites.videos.map { it.bvid })
        assertFalse(holder.state.value.loadingOf(0))
    }

    @Test fun cancellationDoesNotLeavePaginationLocked() = runBlocking {
        val source = Fake(); source.videos = listOf(video(1))
        val holder = LibraryStateHolder(source); holder.loadFavorites()
        source.loadingVideo = { awaitCancellation() }
        val job = launch(start = CoroutineStart.UNDISPATCHED) { holder.loadMoreFolders() }
        job.cancelAndJoin()
        assertFalse(holder.state.value.favorites.loadingMore)
        assertTrue(holder.state.value.favorites.hasMore)
    }

    @Test fun enteringLoadsAllTabsInParallelWithOwnLoadingFlags() = runBlocking {
        // 默认夹视频还没回来时，其它 tab 已各自加载完；切到「自建」不显示默认夹的加载中。
        val source = Fake(); source.videos = listOf(video(1))
        source.created = listOf(FavoriteFolder(10, "自建", 3, ""))
        source.collected = listOf(FavoriteFolder(20, "合集", 38, "", type = 21))
        source.bangumiCards = listOf(BangumiCard(99, "番剧", ""))
        val gate = CompletableDeferred<Unit>()
        source.loadingVideo = { gate.await() }
        val holder = LibraryStateHolder(source)
        val entry = launch(start = CoroutineStart.UNDISPATCHED) { holder.loadAllFavorites() }
        yield()
        val fav = holder.state.value.favorites
        assertTrue(fav.status(0).loading)
        assertEquals(listOf(10L), fav.created.folders.map { it.id })
        assertEquals(listOf(20L), fav.collected.folders.map { it.id })
        assertEquals(99L, fav.bangumi[1]!!.items.single().seasonId)
        assertEquals(99L, fav.bangumi[2]!!.items.single().seasonId)
        holder.selectSubTab(1); holder.loadSubTab()
        assertFalse(holder.state.value.loadingOf(0))
        assertEquals(1, source.createdCalls) // 已加载好的 tab 切过去不重复请求
        gate.complete(Unit); entry.join()
        assertEquals(listOf("BV1"), holder.state.value.favorites.videos.map { it.bvid })
        assertFalse(holder.state.value.favorites.status(0).loading)
    }

    @Test fun failingTabOnlyAffectsItselfAndRetriesWhenSelected() = runBlocking {
        val source = Fake(); source.videos = listOf(video(1)); source.bangumiFails = true
        val holder = LibraryStateHolder(source); holder.loadAllFavorites()
        assertEquals("追番挂了", holder.state.value.favorites.status(3).error)
        assertNull(holder.state.value.errorOf(0))
        assertEquals(listOf("BV1"), holder.state.value.favorites.videos.map { it.bvid })
        source.bangumiFails = false; source.bangumiCards = listOf(BangumiCard(99, "番剧", ""))
        holder.selectSubTab(3); holder.loadSubTab()
        assertNull(holder.state.value.errorOf(0))
        assertEquals(99L, holder.state.value.favorites.bangumi[1]!!.items.single().seasonId)
    }

    @Test fun lateResultOfFirstOpenedFolderCannotFillSecond() = runBlocking {
        val source = Fake(); source.videos = listOf(video(1))
        val gate = CompletableDeferred<Unit>()
        source.loadingVideo = { if (it == 8L) gate.await() }
        val holder = LibraryStateHolder(source)
        holder.openFolder(FavoriteFolder(8, "A", 1, ""))
        val first = launch(start = CoroutineStart.UNDISPATCHED) { holder.loadOpened() }
        holder.closeOpened(); holder.openFolder(FavoriteFolder(9, "B", 1, ""))
        source.videos = listOf(video(2)); holder.loadOpened()
        source.videos = listOf(video(1)); gate.complete(Unit); first.join()
        assertEquals(listOf("BV2"), holder.state.value.favorites.opened!!.videos.map { it.bvid })
        assertFalse(holder.state.value.loadingOf(0))
    }

    @Test fun openingFolderLoadsEvenWhileAnotherTabIsLoading() = runBlocking {
        val source = Fake(); source.videos = listOf(video(1))
        val gate = CompletableDeferred<Unit>()
        source.loadingVideo = { if (it == 1L) gate.await() }
        val holder = LibraryStateHolder(source)
        val first = launch(start = CoroutineStart.UNDISPATCHED) { holder.loadFavorites() }
        holder.openFolder(FavoriteFolder(9, "打开的夹", 1, "")); holder.loadOpened()
        assertEquals(listOf("BV1"), holder.state.value.favorites.opened!!.videos.map { it.bvid })
        gate.complete(Unit); first.join()
    }

    @Test fun defaultFolderIsSelectedByServerId() = runBlocking {
        val source = Fake(); source.defaultId = 2L; source.videos = listOf(video(1))
        val holder = LibraryStateHolder(source); holder.loadFavorites()
        assertEquals(1, holder.state.value.favorites.index)
        assertEquals("目标夹", holder.state.value.favorites.folders[1].title)
    }

    @Test fun subTabsLoadCreatedCollectedAndBangumi() = runBlocking {
        val source = Fake()
        source.created = listOf(
            FavoriteFolder(1, "默认", 0, ""),
            FavoriteFolder(10, "自建", 3, "", type = 0, privateFolder = true, createdAt = 1_700_000_000L),
        )
        source.collected = listOf(FavoriteFolder(20, "合集", 38, "", type = 21))
        source.bangumiCards = listOf(BangumiCard(99, "番剧", "", indexShow = "全12话"))
        val holder = LibraryStateHolder(source)
        holder.selectSubTab(1); holder.loadSubTab()
        assertEquals(1, holder.state.value.favorites.subTab)
        assertEquals(listOf(10L), holder.state.value.favorites.created.folders.map { it.id })
        assertTrue(holder.state.value.favorites.created.folders.single().privateFolder)
        holder.selectSubTab(2); holder.loadSubTab()
        assertEquals(21, holder.state.value.favorites.collected.folders.single().type)
        holder.selectSubTab(3); holder.loadSubTab()
        assertEquals(99L, holder.state.value.favorites.bangumi[1]!!.items.single().seasonId)
        holder.selectSubTab(4); holder.loadSubTab()
        assertEquals(99L, holder.state.value.favorites.bangumi[2]!!.items.single().seasonId)
    }

    @Test fun openingUgcSeasonLoadsSeasonVideosAndBackRestoresTab() = runBlocking {
        val source = Fake(); source.season = listOf(video(5))
        val holder = LibraryStateHolder(source)
        holder.selectSubTab(2); holder.loadSubTab()
        holder.openFolder(FavoriteFolder(20, "合集", 1, "", type = 21))
        holder.loadOpened()
        assertEquals(listOf("BV5"), holder.state.value.favorites.opened?.videos?.map { it.bvid })
        holder.closeOpened()
        assertEquals(2, holder.state.value.favorites.subTab)
        assertNull(holder.state.value.favorites.opened)
    }

    private fun seasonPages(count: Int) = (1..count).associateWith { page -> (0 until 20).map { video((page - 1) * 20L + it) } }

    @Test fun seasonOpensAtFurthestPageAndLoadsEarlierPagesAfterJump() = runBlocking {
        val source = Fake(); source.seasonPages = seasonPages(45)
        val holder = LibraryStateHolder(source)
        holder.openFolder(FavoriteFolder(20, "合集", 900, "", type = 21), startPage = 43, jumpTo = "BV849")
        holder.loadOpened()
        val opened = holder.state.value.favorites.opened!!
        assertEquals(listOf(43), source.seasonRequests)
        assertEquals(43, opened.firstPage); assertEquals("BV840", opened.videos.first().bvid)
        assertEquals("BV849", opened.jumpTo)
        holder.loadPreviousOpened()                       // 定位完成前不向上补页
        assertEquals(listOf(43), source.seasonRequests)
        holder.consumeOpenedJump(); holder.loadPreviousOpened()
        val earlier = holder.state.value.favorites.opened!!
        assertEquals(42, earlier.firstPage); assertEquals("BV820", earlier.videos.first().bvid)
        assertEquals(40, earlier.videos.size)
        holder.loadMoreOpened()
        assertEquals(listOf(43, 42, 44), source.seasonRequests)
        assertEquals("BV879", holder.state.value.favorites.opened!!.videos.last().bvid)
    }

    @Test fun seasonFallsBackToFirstPageWhenTargetIsNotOnItsPage() = runBlocking {
        val source = Fake(); source.seasonPages = seasonPages(3)
        val holder = LibraryStateHolder(source)
        holder.openFolder(FavoriteFolder(20, "合集", 60, "", type = 21), startPage = 3, jumpTo = "BV_gone")
        holder.loadOpened()
        val opened = holder.state.value.favorites.opened!!
        assertEquals(listOf(3, 1), source.seasonRequests)
        assertEquals(1, opened.firstPage); assertFalse(opened.hasPrevious)
        assertNull(opened.jumpTo); assertEquals("BV0", opened.videos.first().bvid)
    }
}
