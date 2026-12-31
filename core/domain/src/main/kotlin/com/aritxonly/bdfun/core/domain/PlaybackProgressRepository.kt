package com.aritxonly.bdfun.core.domain

interface PlaybackProgressRepository {
    fun resumeFor(bvid: String): Long
    fun resumeFor(bvid: String, cid: Long): Long = resumeFor(playbackProgressKey(bvid, cid))
    fun save(bvid: String, cid: Long, positionMs: Long, durationMs: Long) =
        save(playbackProgressKey(bvid, cid), positionMs, durationMs)
    fun save(bvid: String, positionMs: Long, durationMs: Long)
    fun clear(bvid: String)
    /** 观看记录（见 [WatchRecord]）：不受「继续播放」设置影响，播放器按续播的同一节奏上报；默认不记录。 */
    fun recordWatch(bvid: String, cid: Long, positionMs: Long, durationMs: Long) {}
    /** 当前视频所属合集的单集顺序（从 [firstIndex] 起），用于把观看记录换算成"看到第几集"。 */
    fun locateCollection(seasonId: Long, bvids: List<String>, firstIndex: Int = 0) {}
}

enum class ProgressSaveDecision { Skip, Clear, Write }

/** 兼容旧 CSV 记录，保留严格大于结尾保护区和 500→400 的淘汰边界。 */
fun resumePlaybackProgress(raw: String?): Long {
    val parts = raw?.split(",") ?: return 0L
    val position = parts.getOrNull(0)?.toLongOrNull() ?: return 0L
    val duration = parts.getOrNull(1)?.toLongOrNull() ?: 0L
    return if (playbackProgressDecision(position, duration) == ProgressSaveDecision.Write) position else 0L
}
fun playbackProgressDecision(positionMs: Long, durationMs: Long): ProgressSaveDecision = when {
    positionMs < 3000L -> ProgressSaveDecision.Skip
    durationMs > 0 && positionMs > durationMs - 5000L -> ProgressSaveDecision.Clear
    else -> ProgressSaveDecision.Write
}
/** 超过 500 条时按时间戳淘汰到 400 条；[timestampIndex] 是时间戳在 CSV 里的位置。 */
fun playbackProgressEvictions(entries: Map<String, String?>, timestampIndex: Int = 2): List<String> {
    if (entries.size <= 500) return emptyList()
    return entries.entries.sortedBy { it.value?.split(",")?.getOrNull(timestampIndex)?.toLongOrNull() ?: 0L }
        .take((entries.size - 400).coerceAtLeast(0)).map { it.key }
}

/** 未知 cid 保留旧键；已知分 P 独立存储，避免串用其他分 P 的位置。 */
fun playbackProgressKey(bvid: String, cid: Long): String =
    if (cid > 0 && bvid.isNotBlank()) "${bvid}_$cid" else bvid
