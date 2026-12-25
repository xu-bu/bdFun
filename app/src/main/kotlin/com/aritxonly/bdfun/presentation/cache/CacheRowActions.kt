package com.aritxonly.bdfun.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aritxonly.bdfun.BrandPink
import com.aritxonly.bdfun.core.model.cache.CacheStatus


/**
 * 右侧操作：下载中/排队可「暂停」，已暂停可「继续」，失败或等待网络可「重试」；
 * 「详情」只给未完成的条目——完成的点整行就能播放，不需要再单独进详情。
 */
@Composable
internal fun CacheRowActions(
    status: CacheStatus,
    onOpenDetail: () -> Unit,
    onRetry: () -> Unit,
    enabled: Boolean = true,
    onPause: () -> Unit = {},
) {
    Column(horizontalAlignment = Alignment.End) {
        when (status) {
            CacheStatus.Queued, CacheStatus.Downloading -> CacheActionText("暂停", enabled, onPause)
            CacheStatus.Paused -> CacheActionText("继续", enabled, onRetry)
            CacheStatus.Failed, CacheStatus.Waiting -> CacheActionText("重试", enabled, onRetry)
            CacheStatus.Completed -> Unit
        }
        // 详情走在线路由：只带 BV 号，让 VideoActivity 自己拉完整详情/评论。
        if (status != CacheStatus.Completed) {
            CacheActionText("详情", enabled, onOpenDetail, fontSize = 11, vertical = 3)
        }
    }
}

@Composable
private fun CacheActionText(text: String, enabled: Boolean, onClick: () -> Unit, fontSize: Int = 12, vertical: Int = 4) {
    Text(
        text = text,
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .clickable(interactionSource = null, indication = null, enabled = enabled, onClick = onClick)
            .padding(horizontal = 8.dp, vertical = vertical.dp),
        color = BrandPink,
        fontSize = fontSize.sp,
        fontWeight = FontWeight.Normal,
    )
}
