package com.aritxonly.bdfun.core.application

import com.aritxonly.bdfun.core.domain.RECENT_FOLDER_LIMIT
import com.aritxonly.bdfun.core.domain.RecentFolderStorage
import com.aritxonly.bdfun.core.domain.oldestBeyondLimit
import com.aritxonly.bdfun.core.domain.recentFolderKey
import com.aritxonly.bdfun.core.model.library.FavoriteFolder
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** 收藏页本机记忆：收藏/合集最后点开时间（StateFlow 供列表排序订阅）与最后停留的二级 tab，写入同步落盘。 */
class RecentFolderStore(private val storage: RecentFolderStorage?, private val clock: () -> Long = System::currentTimeMillis) {
    private val lock = Any()
    private val mutable = MutableStateFlow(storage?.readAll().orEmpty())
    val openedAt: StateFlow<Map<String, Long>> = mutable.asStateFlow()

    /** 当前快照；界面订阅前用作初值，持续更新走 [openedAt]。 */
    fun snapshot(): Map<String, Long> = mutable.value

    /** 上次停留的二级 tab；越界值（旧版本或损坏）退回默认夹。 */
    val lastSubTab: Int get() = storage?.readLastSubTab()?.takeIf { it in 0..4 } ?: 0

    fun rememberSubTab(tab: Int) {
        if (tab in 0..4) storage?.writeLastSubTab(tab)
    }

    fun markOpened(folder: FavoriteFolder) {
        if (folder.id <= 0L) return
        synchronized(lock) {
            val key = recentFolderKey(folder)
            val now = clock()
            var next = mutable.value + (key to now)
            storage?.write(key, now)
            val stale = oldestBeyondLimit(next, RECENT_FOLDER_LIMIT)
            if (stale.isNotEmpty()) { next = next - stale.toSet(); storage?.remove(stale) }
            mutable.value = next
        }
    }
}
