package com.aritxonly.bdfun.core.model.video

data class Quality(
    val id: Int,
    val label: String,
    val width: Int,
    val height: Int,
    val frameRate: String,
    val codec: String,
    val videoUrl: String,
    /** CDN 替换前的原始地址，CDN 403 时用来重试。 */
    val rawVideoUrl: String = "",
    /** 接口给的备用节点（backup_url，多为其它 CDN）；缓存下载失败时先换这些，再退回原始地址。 */
    val backupVideoUrls: List<String> = emptyList(),
)
