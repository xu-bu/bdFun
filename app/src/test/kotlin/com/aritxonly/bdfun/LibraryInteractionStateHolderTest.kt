package com.aritxonly.bdfun

import com.aritxonly.bdfun.core.model.library.HistoryItem
import com.aritxonly.bdfun.core.model.video.VideoItem
import com.aritxonly.bdfun.feature.library.application.*
import com.aritxonly.bdfun.feature.settings.application.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.map
import org.junit.Assert.*
import org.junit.Test

class LibraryInteractionStateHolderTest {
    private class Fixture : AutoCloseable {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val settings = SettingsStateHolder.create(MemorySettingsPreferences(), TestHistoryCodec, scope)
        val holder = LibraryInteractionStateHolder(settings.general, settings.state.map { Unit }, scope)
        override fun close() { holder.close(); scope.cancel() }
    }
    private fun video(id: Int, title: String = "猫咪", owner: String = "UP") = VideoItem("BV$id", id.toLong(), title, "", owner, "", 1, 0, 0, 1, 0)
    private fun entry(id: Int, title: String = "猫咪", author: String = "UP") = HistoryItem("BV$id", title, "", author, 0, 0, 10, aid = id.toLong())
    @Test fun backClosesTransferBeforeSearchAndBatchWithoutClearingTheirSelection() {
        Fixture().use { f ->
            val h=f.holder; h.toggleSearch(); h.toggleBatch(); h.toggleSelected("BV1")
            h.batchAction("move", 0, LibraryUiState())
            assertFalse(h.back()); assertNull(h.state.value.transferMode)
            assertTrue(h.state.value.searching); assertTrue(h.state.value.batchMode); assertEquals(setOf("BV1"), h.state.value.selected)
            assertFalse(h.back()); assertFalse(h.state.value.searching); assertFalse(h.state.value.batchMode)
            assertTrue(h.state.value.selected.isEmpty()); assertTrue(h.back())
        }
    }
    @Test fun longPressEntersBatchWithThatItemSelected() {
        Fixture().use { f ->
            val h = f.holder
            h.enterBatch("BV2")
            assertTrue(h.state.value.batchMode)
            assertEquals(setOf("BV2"), h.state.value.selected)
            h.toggleSelected("BV1")
            h.enterBatch("BV3")
            assertEquals(setOf("BV3"), h.state.value.selected)
        }
    }
    @Test fun pageChangeClearsOnlyBatchAndSelectionWhileSearchAndTransferRemain() {
        Fixture().use { f ->
            val h=f.holder; h.toggleSearch(); h.submitQuery("猫"); h.toggleBatch(); h.toggleSelected("BV1")
            h.batchAction("copy",0,LibraryUiState()); h.pageChanged()
            assertFalse(h.state.value.batchMode); assertTrue(h.state.value.selected.isEmpty())
            assertTrue(h.state.value.searching); assertEquals("猫",h.state.value.query); assertEquals(2,h.state.value.transferMode)
        }
    }
    @Test fun searchCloseAndBackKeepTheirDifferentOriginalSelectionRules() {
        Fixture().use { f ->
            val h=f.holder; h.toggleBatch(); h.toggleSelected("BV1"); h.toggleSearch(); h.submitQuery("猫")
            h.closeSearch(); assertEquals("",h.state.value.query)
            assertTrue(h.state.value.batchMode); assertEquals(setOf("BV1"),h.state.value.selected)
            h.toggleSearch(); h.submitQuery("猫"); h.toggleSearch()
            assertFalse(h.state.value.searching); assertEquals("",h.state.value.query)
        }
    }
    @Test fun submitTrimsOnlyCommittedQueryAndHistoryUpdatesFromOtherPages() {
        Fixture().use { f ->
            val h=f.holder; h.submitQuery("  CAT  "); assertEquals("CAT",h.state.value.query)
            assertEquals(listOf("CAT"),h.state.value.searchHistory)
            h.submitQuery("   "); assertEquals("CAT",h.state.value.query)
            f.settings.addSearchHistory("external"); assertEquals("external",h.state.value.searchHistory.first())
            h.clearSearchHistory(); assertEquals("",h.state.value.query); assertTrue(h.state.value.searchHistory.isEmpty())
        }
    }
    @Test fun filtersMatchTitlesAndAuthorsIgnoringCaseWithoutChangingOrder() {
        Fixture().use { f ->
            val h=f.holder; h.submitQuery("CAT")
            assertEquals(listOf("BV1","BV2"),h.visibleVideos(listOf(video(1,"Cat"),video(2,"other","cat"),video(3,"dog"))).map { it.bvid })
            assertEquals(listOf("BV2","BV1"),h.visibleEntries(listOf(entry(2,"other","cat"),entry(3,"dog"),entry(1,"Cat"))).map { it.bvid })
        }
    }
    @Test fun watchLaterAllSelectionIncludesFilteredItemsBeyondTwentyVisibleCards() {
        Fixture().use { f ->
            val h=f.holder; val data=LibraryUiState(watchLater=(1..60).map { entry(it) })
            assertEquals(20,h.state.value.watchLaterVisibleCount)
            h.batchAction("all",2,data); assertEquals(60,h.state.value.selected.size)
            h.batchAction("all",2,data); assertTrue(h.state.value.selected.isEmpty())
            h.toggleSelected("stale"); h.batchAction("all",2,data); assertEquals(60,h.state.value.selected.size)
        }
    }
    @Test fun selectAllRetainsCountBasedToggleEvenWhenIdsDiffer() {
        Fixture().use { f ->
            val h=f.holder; h.toggleSelected("other")
            h.batchAction("all",0,LibraryUiState(favorites=FavoriteUiState(videos=listOf(video(1)))))
            assertTrue(h.state.value.selected.isEmpty())
        }
    }
    @Test fun watchLaterCallbacksReadCurrentCountAndFullListSizeAndResetToTwenty() {
        Fixture().use { f ->
            val h=f.holder; var currentSize=0
            val loadMore={ h.showMoreWatchLater(currentSize) }
            currentSize=55; loadMore(); assertEquals(40,h.state.value.watchLaterVisibleCount)
            loadMore(); assertEquals(55,h.state.value.watchLaterVisibleCount)
            h.resetWatchLaterCount(); assertEquals(20,h.state.value.watchLaterVisibleCount)
        }
    }
    @Test fun deleteAndTransferCaptureSelectionBeforeClearingUiAndRespectMode() {
        Fixture().use { f ->
            val h=f.holder; h.toggleBatch(); h.toggleSelected("BV1")
            assertNull(h.batchAction("move",1,LibraryUiState())); assertNull(h.state.value.transferMode)
            h.batchAction("copy",0,LibraryUiState()); val transfer=h.beginTransfer(2)!!
            assertFalse(transfer.moving); assertEquals(setOf("BV1"),transfer.ids)
            assertNull(h.state.value.transferMode); assertFalse(h.state.value.batchMode); assertTrue(h.state.value.selected.isEmpty())
            h.toggleBatch(); h.toggleSelected("BV2"); val delete=h.batchAction("delete",1,LibraryUiState())!!
            assertEquals(LibraryDeleteSelection(1,setOf("BV2")),delete)
            assertFalse(h.state.value.batchMode); assertTrue(h.state.value.selected.isEmpty())
        }
    }
    @Test fun folderBatchSelectsAllCollectedFoldersAndUnfavoriteClearsUi() {
        Fixture().use { f ->
            val h=f.holder
            val folders=(1..3).map { com.aritxonly.bdfun.core.model.library.FavoriteFolder(it.toLong(),"合集$it",1,"",type=21) }
            val data=LibraryUiState(favorites=FavoriteUiState(sub=FavoriteSubState(collected=FolderListState(folders,1,false,true,1))))
            h.enterFolderBatch(2L)
            assertEquals(setOf(2L),h.state.value.folderSelected)
            assertTrue(h.state.value.batchMode); assertTrue(h.state.value.selected.isEmpty())
            h.folderBatchAction("all",data)
            assertEquals(setOf(1L,2L,3L),h.state.value.folderSelected)
            val chosen=h.folderBatchAction("unfavorite",data)!!
            assertEquals(setOf(1L,2L,3L),chosen.ids)
            assertFalse(h.state.value.batchMode); assertTrue(h.state.value.folderSelected.isEmpty())
        }
    }
    @Test fun cacheBatchCapturesSelectionBeforeClearingUi() {
        Fixture().use { f ->
            val h=f.holder; h.toggleBatch(); h.toggleSelected("BV1"); h.toggleSelected("BV2")
            val cache=h.batchAction("cache",2,LibraryUiState(watchLater=listOf(entry(1),entry(2))))!!
            assertEquals(LibraryDeleteSelection(2,setOf("BV1","BV2")),cache)
            assertFalse(h.state.value.batchMode); assertTrue(h.state.value.selected.isEmpty())
        }
    }
    @Test fun closedInteractionRejectsLateUiAndHistoryWrites() {
        Fixture().use { f ->
            val h=f.holder; h.close(); val before=h.state.value
            h.toggleSearch(); h.toggleBatch(); h.toggleSelected("BV1"); h.pageChanged(); h.selectFolder()
            h.submitQuery("late"); h.clearSearchHistory(); h.showMoreWatchLater(60); h.resetWatchLaterCount()
            h.closeSearch(); h.dismissTransfer()
            assertNull(h.batchAction("delete",0,LibraryUiState())); assertNull(h.beginTransfer(1)); assertFalse(h.back())
            f.settings.addSearchHistory("new owner")
            assertEquals(before,h.state.value); assertEquals(listOf("new owner"),f.settings.searchHistory)
        }
    }
}
