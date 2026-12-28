package com.aritxonly.bdfun.core.model.video

data class PlayInfo(
    val qualities: List<Quality>,
    val audioUrl: String?,
    val fallbackUrl: String?,
    val durationMs: Long,
    val acceptQuality: List<Int>,
    /** CDN 替换前的原始音轨/兜底地址。 */
    val rawAudioUrl: String? = null,
    val rawFallbackUrl: String? = null,
    /** 音轨的备用节点（backup_url）。 */
    val audioBackupUrls: List<String> = emptyList(),
    /** 选中音轨的流 id（30216/30232/30280…），用作磁盘缓存键；0 表示未知。 */
    val audioId: Int = 0,
) {
    val isDash: Boolean get() = qualities.isNotEmpty() && audioUrl != null
}
