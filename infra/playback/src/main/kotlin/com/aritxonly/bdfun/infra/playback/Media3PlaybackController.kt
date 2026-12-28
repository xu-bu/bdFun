package com.aritxonly.bdfun.infra.playback

import com.aritxonly.bdfun.core.application.reducePlaybackSnapshot
import android.content.Context
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.PlaybackException
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import com.aritxonly.bdfun.core.application.*
import kotlinx.coroutines.*
import com.aritxonly.bdfun.core.domain.playbackNetworkRetryDelay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.CopyOnWriteArrayList

/** 保留原解码、音频焦点；所有传输命令只落到这一适配器。 */
class Media3PlaybackController(
    context: Context,
    decoderMode: Int,
    private val buffering: com.aritxonly.bdfun.core.domain.buffering.BufferSession,
    private val bufferOptions: () -> Pair<String, Boolean>,
    diagnosticLog: ((String) -> Unit)? = null,
) : PlaybackController {
    private val appContext = context.applicationContext
    private val network = PlaybackNetworkMonitor(appContext)
    val player: ExoPlayer = buildPlayer(appContext, decoderMode, buffering, diagnosticLog, network)
    private val diagnostics = diagnosticLog?.let { PlaybackDiagnostics(appContext, it) }
    private val mutableState = MutableStateFlow(PlaybackSnapshot())
    override val state = mutableState.asStateFlow()
    private val listeners = CopyOnWriteArrayList<PlaybackController.Listener>()
    private var released = false
    private var lastSource: PlaybackSource? = null
    private var sourceRevision = 0L
    private var retryCount = 0
    /** 每个新源只允许一次「丢弃续播位置从头播」的兜底，避免坏位置反复打挂播放器。 */
    private var resumeFallbackTried = false
    private val recoveryScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var retryJob: Job? = null
    // 后台整段预下载（无限向后缓冲），每次换播放源取消旧任务；IO 线程，阻塞读取可被中断。
    private val prefetchScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var prefetchJob: Job? = null
    @Volatile private var videoTrackDisabled = false
    private val prefetchLog = diagnosticLog
    private var mediaKey: String? = null
    private val observer = object : Player.Listener {
        override fun onRenderedFirstFrame() { listeners.forEach { it.onRenderedFirstFrame() } }
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            refresh()
            if (isPlaying) mutableState.value = mutableState.value.copy(ended = false)
            listeners.forEach { it.onPlayingChanged(isPlaying) }
        }
        override fun onPlaybackStateChanged(playbackState: Int) {
            refresh()
            listeners.forEach { it.onPhaseChanged(mutableState.value.phase) }
        }
        override fun onPlayerError(error: PlaybackException) {
            buffering.invalidate()
            val failure = PlaybackFailure(error.errorCodeName, error.message)
            mutableState.value = mutableState.value.copy(error = failure)
            if (retryNetworkFailure(failure)) return
            // 越界续播位置引发的错误不属于网络类；丢弃位置从头再播一次。
            if (retryWithoutResume()) return
            listeners.forEach { it.onError(failure) }
        }
    }
    init {
        player.addListener(observer)
        diagnostics?.let(player::addAnalyticsListener)
    }

    override fun currentPositionMs(): Long = if (released) mutableState.value.positionMs else player.currentPosition

    override fun refresh(): PlaybackSnapshot {
        if (released) return mutableState.value
        network.update(player)
        videoTrackDisabled = androidx.media3.common.C.TRACK_TYPE_VIDEO in player.trackSelectionParameters.disabledTrackTypes
        diagnostics?.sample(player)
        val phase = when (player.playbackState) {
            Player.STATE_BUFFERING -> PlaybackPhase.Buffering
            Player.STATE_READY -> PlaybackPhase.Ready
            Player.STATE_ENDED -> PlaybackPhase.Ended
            else -> PlaybackPhase.Idle
        }
        val (owner, enabled) = bufferOptions()
        buffering.configure(owner, enabled)
        buffering.sample(android.os.SystemClock.elapsedRealtime(), player.isPlaying,
            phase == PlaybackPhase.Buffering, phase == PlaybackPhase.Ended)
        // 值没变就不重新发布（暂停/缓冲时轮询仍会调用），避免无意义地惊动观察者。
        val next = reducePlaybackSnapshot(mutableState.value,
            phase, player.isPlaying, player.playWhenReady, player.currentPosition,
            player.bufferedPosition, player.duration, player.playbackParameters.speed,
        )
        if (next != mutableState.value) mutableState.value = next
        return mutableState.value
    }

    override fun prepare(source: PlaybackSource) = prepareSource(source, recovering = false)

    private fun prepareSource(source: PlaybackSource, recovering: Boolean, fromStart: Boolean = false) {
        if (released) return
        if (!recovering) {
            sourceRevision++
            retryJob?.cancel()
            retryCount = 0
            resumeFallbackTried = false
        }
        lastSource = source
        // 从头兜底时必须跳过同 mediaKey 的实时位置继承，否则坏位置会被原样带回。
        val continued = if (fromStart) source.copy(resumePositionMs = 0L)
        else continuePlaybackSource(mediaKey, source, refresh())
        buffering.begin(source.mediaKey ?: source.videoUrl)
        val http = DefaultHttpDataSource.Factory()
            .setConnectTimeoutMs(15_000).setReadTimeoutMs(30_000).setUserAgent(source.userAgent).setDefaultRequestProperties(source.headers)
        val raw = DefaultDataSource.Factory(appContext, http)
        // 网络源套磁盘缓存：播过的片段落盘，seek 回退命中本地数据秒开；本地已下载视频直读。
        val videoFactory = if (isCacheableUrl(source.videoUrl)) cachedDataSourceFactory(appContext, raw) else raw
        val video: MediaSource = ProgressiveMediaSource.Factory(videoFactory)
            .createMediaSource(cachedMediaItem(source.videoUrl, source.videoCacheKey))
        val audioUrl = source.audioUrl
        val media = if (audioUrl.isNullOrBlank()) video else MergingMediaSource(video,
            ProgressiveMediaSource.Factory(
                if (isCacheableUrl(audioUrl)) cachedDataSourceFactory(appContext, raw) else raw,
            ).createMediaSource(cachedMediaItem(audioUrl, source.audioCacheKey)))
        // 打开新视频时看一眼磁盘：在后台预下载和本次播放写入之前算，反映的是「之前就缓存过」。
        val hit = if (recovering) mutableState.value.cacheHit
            else diskCacheHit(source.videoUrl, source.videoCacheKey)?.let { PlaybackCacheHit(sourceRevision, it) }
        mutableState.value = mutableState.value.copy(error = null, cacheHit = hit)
        // 起始位置随媒体源一次提交，避免 prepare 后再 seek 短暂发布零进度。
        // 位置必须在媒体时长内，否则合并源 seek 会直接失败（表现为根本播不了）。
        mediaKey = continued.mediaKey
        val startMs = clampResumePositionMs(continued.resumePositionMs, continued.durationMs)
        player.setMediaSource(media, startMs)
        player.prepare()
        player.playWhenReady = continued.autoPlay
        player.setPlaybackSpeed(continued.speed)
        refresh()
        prefetchRest(source, raw)
    }

    /** 显式缓存键挂在 MediaItem 上：CacheDataSource 读写都用它，而不是带签名的地址。 */
    private fun cachedMediaItem(url: String, cacheKey: String?): MediaItem =
        MediaItem.Builder().setUri(url).apply { if (cacheKey != null) setCustomCacheKey(cacheKey) }.build()

    /** 视频轨已在磁盘上的比例（%），-1 为总长未知；不到 1 MiB 或不可缓存时视为没命中。 */
    private fun diskCacheHit(url: String, cacheKey: String?): Int? {
        if (!isCacheableUrl(url)) return null
        return runCatching {
            val cache = PlaybackDiskCache.get(appContext)
            val key = cacheKey ?: playbackCacheKey(url)
            val cached = cache.getCachedBytes(key, 0, androidx.media3.common.C.LENGTH_UNSET.toLong())
            val length = androidx.media3.datasource.cache.ContentMetadata.getContentLength(cache.getContentMetadata(key))
            cacheHitPercent(cached, length)
        }.getOrNull()
    }

    /**
     * 把整个视频预下载到磁盘缓存：先等几秒让首屏起播独占带宽，再顺序下载音轨、视频轨。
     * CacheWriter 只补缓存里缺的片段，播放器读到这些位置时直接命中本地数据，不会再因网络卡顿。
     */
    private fun prefetchRest(source: PlaybackSource, raw: androidx.media3.datasource.DataSource.Factory) {
        prefetchJob?.cancel()
        val revision = sourceRevision
        prefetchJob = prefetchScope.launch {
            delay(PREFETCH_START_DELAY_MS)
            for (url in prefetchUrls(source.videoUrl, source.audioUrl, videoTrackDisabled)) {
                if (revision != sourceRevision || released) return@launch
                val dataSource = cachedDataSourceFactory(appContext, raw).createDataSource()
                val key = if (url == source.videoUrl) source.videoCacheKey else source.audioCacheKey
                val spec = androidx.media3.datasource.DataSpec.Builder().setUri(android.net.Uri.parse(url)).setKey(key).build()
                val writer = androidx.media3.datasource.cache.CacheWriter(dataSource, spec, null, null)
                try {
                    runInterruptible { writer.cache() }
                } catch (cancel: CancellationException) {
                    throw cancel
                } catch (failure: Exception) {
                    // 直链过期、断网、磁盘满：放弃预下载，播放器照常按需加载。
                    prefetchLog?.invoke("prefetch stopped: ${failure.javaClass.simpleName} ${failure.message}")
                    return@launch
                }
            }
        }
    }
    private fun retryNetworkFailure(failure: PlaybackFailure): Boolean {
        if (released || lastSource == null) return false
        val waitMs = playbackNetworkRetryDelay(failure.code, retryCount) ?: return false
        val revision = sourceRevision
        retryCount++
        retryJob?.cancel()
        retryJob = recoveryScope.launch {
            delay(waitMs)
            if (released || revision != sourceRevision) return@launch
            val current = refresh()
            val source = lastSource ?: return@launch
            // 重试属于传输层，页面退出交接后台后也有效；位置/暂停/倍速在执行时读取。
            if (retryCount <= 1) {
                // 第一次重试只在同一媒体源内恢复：已缓冲的片段和解码器都留着，网络抖一下不用整条重搭。
                player.seekTo(current.positionMs)
                player.playWhenReady = current.playWhenReady
                player.prepare()
                refresh()
            } else {
                prepareSource(source.copy(resumePositionMs = current.positionMs,
                    autoPlay = current.playWhenReady, speed = current.speed), recovering = true)
            }
        }
        return true
    }

    /**
     * 续播位置越界/源异常时，Media3 会抛非网络类错误，网络重试白名单接不住，
     * 于是直接走到「播放失败」。此时丢弃恢复位置从头重建一次源，至少保证能播。
     * 每个源只兜底一次，避免坏位置反复触发。
     */
    private fun retryWithoutResume(): Boolean {
        val source = lastSource ?: return false
        if (resumeFallbackTried || source.resumePositionMs <= 0L) return false
        resumeFallbackTried = true
        val revision = sourceRevision
        retryJob?.cancel()
        retryJob = recoveryScope.launch {
            if (released || revision != sourceRevision) return@launch
            prepareSource(source, recovering = true, fromStart = true)
        }
        return true
    }

    override fun play() { if (!released) { player.play(); refresh() } }
    override fun pause() { if (!released) { player.pause(); refresh() } }
    override fun seekTo(positionMs: Long) {
        if (!released) {
            player.seekTo(positionMs)
            refresh()
            // 投屏会话挂了 Listener 在手机上，这里把 seek 广播出去同步电视。
            listeners.forEach { runCatching { it.onSeek(positionMs) } }
        }
    }
    override fun setSpeed(speed: Float) { if (!released) { player.setPlaybackSpeed(speed); refresh() } }
    override fun setMuted(muted: Boolean) {
        if (!released) player.volume = if (muted) 0f else 1f
    }
    override fun acknowledgeEnd() { mutableState.value = mutableState.value.copy(ended = false) }
    override fun addListener(listener: PlaybackController.Listener) { listeners.addIfAbsent(listener) }
    override fun removeListener(listener: PlaybackController.Listener) { listeners.remove(listener) }
    override fun release() {
        // 后台退出入口可能从清理执行器调用，Media3 仍须在 applicationLooper 释放。
        if (android.os.Looper.myLooper() != player.applicationLooper) {
            android.os.Handler(player.applicationLooper).post { release() }
            return
        }
        if (released) return
        refresh()
        buffering.finish()
        released = true
        sourceRevision++
        recoveryScope.cancel()
        prefetchScope.cancel()
        player.removeListener(observer)
        listeners.clear()
        player.release()
        mutableState.value = mutableState.value.copy(playing = false, playWhenReady = false, phase = PlaybackPhase.Idle)
    }
}

/** 首屏起播先独占带宽几秒，再开始后台整段预下载。 */
private const val PREFETCH_START_DELAY_MS = 3_000L
