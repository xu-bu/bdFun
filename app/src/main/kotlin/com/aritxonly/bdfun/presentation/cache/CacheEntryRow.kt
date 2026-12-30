package com.aritxonly.bdfun.ui

import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.dp
import com.aritxonly.bdfun.core.application.DownloadQueueStateHolder
import com.aritxonly.bdfun.core.model.cache.CacheStatus
import com.aritxonly.bdfun.core.model.cache.CachedVideo
import com.aritxonly.bdfun.core.model.video.VideoItem
import com.aritxonly.teak.common.settings.TeakSettingsCard
import top.yukonga.miuix.kmp.basic.Checkbox

/**
 * 单条缓存：左滑露出删除键（单条删除）；长按进入批量管理模式，管理模式下点击=勾选。
 * 两种操作互斥——管理模式开启时禁用左滑，避免手势互相干扰。
 */
@Composable
internal fun CacheEntryRow(
    entry: CachedVideo,
    queue: DownloadQueueStateHolder,
    manageMode: Boolean,
    selected: Boolean,
    onEnterManage: () -> Unit,
    onToggleSelect: () -> Unit,
    onDelete: (String) -> Unit,
    onOpen: (VideoItem) -> Unit,
    onOpenDetail: (String) -> Unit,
) {
    val context = LocalContext.current
    val oneTake = rememberOneTakeAnchor()
    val cacheRadiusPx = with(LocalDensity.current) { 16.dp.toPx() }
    var revealed by remember { mutableStateOf(false) }
    CacheSwipeRow(
        isRevealed = revealed,
        onRevealChange = { revealed = it },
        enabled = !manageMode,
        onDelete = { onDelete(entry.id) },
        modifier = Modifier.padding(bottom = 10.dp).then(oneTake.modifier),
    ) {
        Box(
            modifier = Modifier.combinedClickable(
                interactionSource = null,
                indication = null,
                onClick = {
                    when {
                        revealed -> revealed = false
                        manageMode -> onToggleSelect()
                        entry.status != CacheStatus.Completed -> Unit
                        else -> oneTake.open(
                            context = context,
                            video = queue.video(entry),
                            radiusPx = cacheRadiusPx,
                            startFullscreen = true,
                        ) { onOpen(queue.video(entry)) }
                    }
                },
                // 展开态下长按：先收起再进批量，一次手势完成，不必先点空白收起。
                onLongClick = {
                    if (revealed) revealed = false
                    onEnterManage()
                },
            ),
        ) {
            TeakSettingsCard {
                CacheRow(
                    entry = entry,
                    cover = queue.cover(entry),
                    onOpenDetail = {
                        val bvid = entry.bvid
                        if (bvid.isBlank()) {
                            context.showToast("该缓存缺少视频标识，无法打开详情")
                        } else {
                            onOpenDetail(bvid)
                        }
                    },
                    onRetry = {
                        val resuming = entry.status == CacheStatus.Paused
                        val waiting = entry.status == CacheStatus.Waiting
                        if (queue.retry(entry.id)) {
                            context.showToast(when { resuming -> "继续缓存…"; waiting -> "正在获取下载地址…"; else -> "正在重新缓存…" })
                        } else {
                            context.showToast("暂时无法重试，可左滑删除后重新缓存")
                        }
                    },
                    onPause = { queue.pause(entry.id) },
                    selection = if (manageMode) {
                        { CacheSelectCheckbox(selected) }
                    } else {
                        null
                    },
                    actionsEnabled = !revealed,
                )
            }
        }
    }
}

@Composable
private fun CacheSelectCheckbox(selected: Boolean) {
    Checkbox(
        state = if (selected) ToggleableState.On else ToggleableState.Off,
        onClick = null,
    )
}
