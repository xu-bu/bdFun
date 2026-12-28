package com.aritxonly.bdfun.infra.playback

import android.app.ActivityManager
import android.content.Context
import android.os.SystemClock
import androidx.media3.exoplayer.ExoPlayer

private const val MIB = 1024 * 1024

/** 预算只覆盖 Media3 分配器，为页面、解码器和并存的播放器保留堆空间。 */
internal fun playbackByteLimit(heapMiB: Int, lowMemory: Boolean, demandBps: Long): Int {
    val ceiling = when {
        lowMemory || heapMiB < 256 -> 48
        heapMiB < 384 -> 64
        heapMiB < 512 -> 96
        heapMiB < 768 -> 128
        else -> 192
    }
    val desired = when {
        demandBps >= 24_000_000 -> 192
        demandBps >= 12_000_000 -> 128
        demandBps >= 6_000_000 -> 96
        else -> 64
    }
    return minOf(ceiling, desired) * MIB
}

/**
 * 按当前码率与内存压力给出播放缓冲的字节上限（上游 19f556df 的内存部分）。
 * 上游还按实际读取吞吐判定「受限」并换线，那部分依赖上游独有的 AlternateDataSource，本分支未移植，
 * 所以 [constrained] 恒为 false，缓冲策略只用到 [byteLimit]。
 */
internal class PlaybackNetworkMonitor(context: Context) {
    private val manager = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
    private val memory = ActivityManager.MemoryInfo()
    private var nextMemoryCheck = 0L

    @Volatile var byteLimit = playbackByteLimit(manager.memoryClass, manager.isLowRamDevice, 0)
        private set
    val constrained: Boolean get() = false

    // 仅由主线程读取播放器，加载线程只消费这里发布的快照。
    @Synchronized fun update(player: ExoPlayer) {
        val now = SystemClock.elapsedRealtime()
        if (now >= nextMemoryCheck) {
            manager.getMemoryInfo(memory)
            nextMemoryCheck = now + 5_000
        }
        val speed = player.playbackParameters.speed.coerceAtLeast(0.1f)
        val video = player.videoFormat?.bitrate ?: 0
        val audio = player.audioFormat?.bitrate?.coerceAtLeast(0) ?: 0
        val rate = if (video > 1) ((video.toLong() + audio) * speed).toLong() else 0L
        byteLimit = playbackByteLimit(manager.memoryClass, manager.isLowRamDevice || memory.lowMemory, rate)
    }
}
