package com.aritxonly.bdfun.feature.library.application

import com.aritxonly.bdfun.core.model.library.FavoriteFolder
import com.aritxonly.bdfun.core.model.library.HistoryItem
import com.aritxonly.bdfun.core.model.pgc.BangumiCard
import com.aritxonly.bdfun.core.model.video.VideoItem

internal data class FolderListState(
    val folders: List<FavoriteFolder> = emptyList(), val page: Int = 1,
    val hasMore: Boolean = false, val ready: Boolean = false, val revision: Int = 0,
)
internal data class BangumiListState(
    val items: List<BangumiCard> = emptyList(), val page: Int = 1,
    val hasMore: Boolean = false, val ready: Boolean = false, val revision: Int = 0,
)
internal data class OpenedFolderState(
    val folder: FavoriteFolder, val videos: List<VideoItem> = emptyList(), val page: Int = 1,
    val hasMore: Boolean = false, val loadingMore: Boolean = false, val ready: Boolean = false,
    val revision: Int = 0,
    /** 已加载的最早一页；合集从看过的最远一集所在页打开时大于 1，向上滑动再补更早的页。 */
    val firstPage: Int = 1,
    /** 打开后要定位到的视频（合集看过的最远一集）；列表滚动到位后清空。 */
    val jumpTo: String? = null,
) {
    val hasPrevious get() = firstPage > 1
}

/** 打开的收藏夹在 [FavoriteSubState.status] 里的键；0..4 为五个二级 tab 本身。 */
internal const val FAVORITE_OPENED_SLOT = 5

/**
 * 收藏页每个二级 tab（以及打开的收藏夹）各自的加载状态与版本号。
 * 进入收藏页时五个 tab 并行加载，互不拦截、互不覆盖：一个 tab 失败只影响它自己。
 */
internal data class FavoriteSlotStatus(val loading: Boolean = false, val error: String? = null, val revision: Int = 0)

/** 收藏页二级 tab 的独立状态；单独成组以控制 FavoriteUiState 主构造参数数量（审计上限 12）。 */
internal data class FavoriteSubState(
    val tab: Int = 0, val defaultFolderId: Long = 0L,
    val created: FolderListState = FolderListState(), val collected: FolderListState = FolderListState(),
    val bangumi: Map<Int, BangumiListState> = emptyMap(), val opened: OpenedFolderState? = null,
    val status: Map<Int, FavoriteSlotStatus> = emptyMap(),
)

internal data class FavoriteUiState(
    val folders: List<FavoriteFolder> = emptyList(), val index: Int = 0,
    val videos: List<VideoItem> = emptyList(), val page: Int = 1,
    val hasMore: Boolean = false, val loadingMore: Boolean = false, val ready: Boolean = false,
    val revision: Int = 0,
    val sub: FavoriteSubState = FavoriteSubState(),
) {
    // 读取兼容属性：让 favorites.subTab 等既有写法保持不变，只需改构造/copy 调用点。
    val subTab get() = sub.tab
    val defaultFolderId get() = sub.defaultFolderId
    val created get() = sub.created
    val collected get() = sub.collected
    val bangumi get() = sub.bangumi
    val opened get() = sub.opened
    fun status(slot: Int) = sub.status[slot] ?: FavoriteSlotStatus()
    /** 当前看到的页面：打开的收藏夹优先，否则是选中的二级 tab。 */
    val currentStatus get() = status(if (opened != null) FAVORITE_OPENED_SLOT else subTab)
    /** 该二级 tab 是否已有可显示的结果（成功或已确认为空）；未就绪或出错时切过去会重新加载。 */
    fun slotReady(slot: Int) = when (slot) {
        0 -> ready
        1 -> created.ready
        2 -> collected.ready
        3 -> bangumi[1]?.ready == true
        4 -> bangumi[2]?.ready == true
        else -> opened?.ready == true
    }
}
internal data class HistoryUiState(
    val entries: List<HistoryItem> = emptyList(), val max: Long = 0, val viewAt: Long = 0,
    val business: String = "", val hasMore: Boolean = false, val loadingMore: Boolean = false,
    val revision: Int = 0,
)
internal data class LibraryUiState(
    val favorites: FavoriteUiState = FavoriteUiState(), val history: HistoryUiState = HistoryUiState(),
    val watchLater: List<HistoryItem> = emptyList(), val loading: Map<Int, Boolean> = emptyMap(),
    val errors: Map<Int, String?> = emptyMap(), val busy: Boolean = false,
) {
    /** 收藏页（mode 0）按当前二级 tab 取自己的状态；历史 / 稍后再看沿用原 map。 */
    fun loadingOf(mode: Int) = if (mode == 0) favorites.currentStatus.loading else loading[mode] == true
    fun errorOf(mode: Int) = if (mode == 0) favorites.currentStatus.error else errors[mode]
}
