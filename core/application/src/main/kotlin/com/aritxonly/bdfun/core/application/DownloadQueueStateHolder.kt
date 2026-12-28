package com.aritxonly.bdfun.core.application

import com.aritxonly.bdfun.core.common.AppError
import com.aritxonly.bdfun.core.common.Outcome
import com.aritxonly.bdfun.core.domain.*
import com.aritxonly.bdfun.core.model.cache.*
import com.aritxonly.bdfun.core.model.video.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.withPermit
import java.util.concurrent.ConcurrentHashMap

/** 重试时重新解析出的下载直链（B 站链接有时效，失败后必须现取）。 */
data class CacheRetryUrls(
    val videoUrl: String, val audioUrl: String,
    /** 主地址失败（如替换后的 CDN 节点 404）时依次尝试：备用节点，最后是 CDN 替换前的原始地址。 */
    val videoFallbacks: List<String> = emptyList(), val audioFallbacks: List<String> = emptyList(),
    /** 等待网络的占位条目联网后才拿到的 cid/清晰度/详情；普通重试为 null。 */
    val resolved: CacheResolvedVideo? = null,
)

/** 占位条目联网解析出的视频信息，写回条目后再开始下载。 */
data class CacheResolvedVideo(
    val aid: Long, val cid: Long, val durationSec: Int, val title: String, val cover: String,
    val ownerName: String, val ownerMid: Long, val qualityId: Int, val qualityLabel: String,
)

/** 同时下载的任务数：一口气缓存一批时其余排队，不会同时向服务器开五六条连接。 */
const val MAX_PARALLEL_CACHE_DOWNLOADS = 2

/** 进程下载队列；每个任务有独立身份，旧回调和 finally 不得覆盖同 id 的重下任务。 */
class DownloadQueueStateHolder(private val storage: VideoCacheStorage, transfer: VideoCacheTransfer,
    private val scope: CoroutineScope, private val uiDispatcher: CoroutineDispatcher,
    private val startService: () -> Unit, private val now: () -> Long = System::currentTimeMillis) {
    /**
     * 失败项重试用的直链解析器，由 app 层注入（需要 videoRepository + playInfo，core 层拿不到）。
     * 未注入时 [retry] 返回 false，调用方提示用户。
     */
    private var retryResolver: (suspend (CachedVideo) -> Outcome<CacheRetryUrls>)? = null
    fun setRetryResolver(resolver: suspend (CachedVideo) -> Outcome<CacheRetryUrls>) {
        retryResolver = resolver
    }
    /** 缓存时一并拉弹幕的来源（app 层注入）；未注入或失败时离线播放退回联网加载弹幕。 */
    private var danmakuSource: (suspend (cid: Long, durationSec: Int) -> List<DanmakuItem>?)? = null
    fun setDanmakuSource(source: suspend (cid: Long, durationSec: Int) -> List<DanmakuItem>?) { danmakuSource = source }
    fun danmaku(entry: CachedVideo): List<DanmakuItem>? = storage.readDanmaku(entry.id)
    /** 联网拉到更新的弹幕后写回离线缓存；条目已删除时不写（writeDanmaku 也不会重建目录）。 */
    fun updateDanmaku(entry: CachedVideo, items: List<DanmakuItem>) {
        if (!closed && items.isNotEmpty() && this.items.any { it.id == entry.id }) storage.writeDanmaku(entry.id, items)
    }

    private val mutable = MutableStateFlow<List<CachedVideo>>(emptyList())
    val state = mutable.asStateFlow()
    val items get() = state.value
    private val playback = CachedVideoPlayback(storage)
    private val runner = CacheDownloadRunner(storage, transfer, now)
    private val jobs = ConcurrentHashMap<String, Job>()
    private val slots = kotlinx.coroutines.sync.Semaphore(MAX_PARALLEL_CACHE_DOWNLOADS)
    private val tokens = ConcurrentHashMap<String, Any>()
    private val deletedDuringLoad = ConcurrentHashMap.newKeySet<String>()
    private var loadJob: Job? = null
    @Volatile private var loaded = false
    @Volatile private var started = false
    @Volatile private var closed = false
    private var onLoaded: (() -> Unit)? = null
    /**
     * 注册本地存储读取完成后的回调；若此刻已加载完则立即调用一次。
     * 用于冷启动时等失败项从磁盘恢复后再发起自动重试——注册晚于加载完成也能生效。
     */
    fun setOnLoaded(action: () -> Unit) {
        onLoaded = action
        if (loaded) action()
    }
    fun initialize() {
        synchronized(this) {
            if (started || closed) return
            started = true
        }
        loadJob = scope.launch {
            val cached = storage.read()
            withContext(uiDispatcher) {
                if (closed) return@withContext
                mutable.update { current ->
                    val ids = current.mapTo(HashSet()) { it.id }
                    current + cached.filter { it.id !in ids && it.id !in deletedDuringLoad }
                }
                loaded = true
                val hadDeletions = deletedDuringLoad.isNotEmpty()
                deletedDuringLoad.clear()
                if (hadDeletions) persistNow()
                onLoaded?.invoke()
            }
        }
    }
    fun hasActive() = items.any { it.status == CacheStatus.Queued || it.status == CacheStatus.Downloading }
    fun findPlayable(bvid: String, cid: Long): CachedVideo? = items.firstOrNull { entry ->
        entry.status == CacheStatus.Completed && entry.bvid == bvid && (cid <= 0L || entry.cid == cid) &&
            storage.exists(entry.videoPath) && (entry.audioPath.isBlank() || storage.exists(entry.audioPath))
    }
    fun cover(entry: CachedVideo) = playback.cover(entry)
    fun video(entry: CachedVideo) = playback.video(entry)
    fun detail(entry: CachedVideo) = playback.detail(entry)
    fun playInfo(entry: CachedVideo) = playback.playInfo(entry)
    fun enqueue(detail: VideoDetail, quality: Quality, cid: Long, audioUrl: String?, durationSec: Int,
        audioFallbacks: List<String> = emptyList()): Boolean {
        if (!started || closed || audioUrl.isNullOrBlank()) return false
        val id = "${detail.bvid}_${cid}_${quality.id}"
        val existing = items.firstOrNull { it.id == id }
        if (existing != null && existing.status != CacheStatus.Failed) return false
        // 同一视频已有等待网络的占位，或占位联网后解析成了同一 P 同一清晰度：不重复下载。
        if (items.any { it.id != id && it.bvid == detail.bvid && it.status != CacheStatus.Failed &&
                (it.status == CacheStatus.Waiting || (it.cid == cid && it.qualityId == quality.id)) }) return false
        val destination = storage.prepare(id)
        val entry = CachedVideo(id, CacheVideoInfo(detail.bvid, detail.aid, cid, detail.title, detail.cover,
            detail.ownerName, detail.ownerMid, durationSec), CacheVideoFiles(quality.id, quality.label), CacheTransferState(), now())
        mutable.update { it.filterNot { old -> old.id == id } + entry }
        autoRetried.remove(id)
        val token = Any()
        tokens[id] = token
        persistNow()
        startService()
        val request = CacheDownloadRequest(entry, quality.videoUrl, audioUrl, destination,
            quality.backupVideoUrls + quality.rawVideoUrl, audioFallbacks)
        val job = scope.launch(start = CoroutineStart.LAZY) { run(request, token) }
        jobs[id] = job
        job.start()
        saveDanmaku(id, cid, durationSec)
        return true
    }
    private fun saveDanmaku(id: String, cid: Long, durationSec: Int) {
        val source = danmakuSource ?: return
        scope.launch {
            val loaded = try { source(cid, durationSec) } catch (e: CancellationException) { throw e } catch (e: Exception) { null }
            // 删除后不再写回；writeDanmaku 也不会重建已删除的目录。
            if (!loaded.isNullOrEmpty() && !closed && items.any { it.id == id }) storage.writeDanmaku(id, loaded)
        }
    }
    /**
     * 暂停排队中/下载中的任务：用占位标记替换 token，让正在跑的任务停下、迟到回调写不回来；
     * 与删除不同，占位标记让取消路径不清 .part，继续时（[retry]）按 Range 断点续传。
     */
    fun pause(id: String): Boolean {
        if (closed) return false
        val entry = items.firstOrNull { it.id == id } ?: return false
        if (entry.status != CacheStatus.Queued && entry.status != CacheStatus.Downloading) return false
        tokens[id] = pausedMarker
        jobs.remove(id)?.cancel()
        mutable.update { list -> list.map {
            if (it.id == id) it.copy(transfer = it.transfer.copy(status = CacheStatus.Paused, speedBps = 0L)) else it
        } }
        persistNow()
        return true
    }
    private val pausedMarker = Any()

    /**
     * 没网时先占位：条目立刻出现在缓存列表（等待网络），还没有 cid/清晰度/直链；
     * 联网后由 [retryWaiting]（或用户点重试）取详情和直链再下载。同一视频已在列表里时不重复添加。
     */
    fun enqueueWaiting(info: CacheVideoInfo): Boolean {
        if (!started || closed || info.bvid.isBlank()) return false
        if (items.any { it.bvid == info.bvid && it.status != CacheStatus.Failed }) return false
        val id = "${info.bvid}_wait"
        val entry = CachedVideo(id, info, CacheVideoFiles(0, ""),
            CacheTransferState(status = CacheStatus.Waiting), now(), error = WAITING_TEXT)
        mutable.update { it.filterNot { old -> old.id == id } + entry }
        persistNow()
        return true
    }

    /** 联网后把所有等待网络的条目交给重试流程；返回发起数量。 */
    fun retryWaiting(): Int {
        if (closed) return 0
        return items.filter { it.status == CacheStatus.Waiting }.map { it.id }.count { retry(it) }
    }

    /**
     * 重试失败项 / 继续已暂停项 / 解析等待网络的占位：重新解析直链后从已有 .part 断点续传。
     * 返回 false 表示不可重试（解析器缺失/条目不存在/不是失败、暂停或等待网络）。
     * 解析在后台进行，期间条目保持 Queued 并显示"正在重试…"；占位解析失败仍回到等待网络。
     */
    fun retry(id: String): Boolean {
        if (closed) return false
        val entry = items.firstOrNull { it.id == id } ?: return false
        val waiting = entry.status == CacheStatus.Waiting
        if (entry.status != CacheStatus.Failed && entry.status != CacheStatus.Paused && !waiting) return false
        val resolver = retryResolver ?: return false
        // 重置状态并给新 token，让旧回调/finally 不会覆盖这次重试；保留 bytes/progress 供断点续传显示。
        mutable.update { list -> list.map {
            if (it.id == id) it.copy(transfer = it.transfer.copy(status = CacheStatus.Queued, speedBps = 0L), error = null) else it
        } }
        persistNow()
        startService()
        val token = Any()
        tokens[id] = token
        val job = scope.launch(start = CoroutineStart.LAZY) {
            val urls = when (val r = resolver(entry)) {
                is Outcome.Success -> r.value
                is Outcome.Failure -> {
                    withContext(uiDispatcher) {
                        if (tokens[id] === token) mutable.update { list -> list.map {
                            if (it.id == id) it.copy(
                                transfer = it.transfer.copy(
                                    status = if (waiting) CacheStatus.Waiting else CacheStatus.Failed, speedBps = 0L),
                                error = if (waiting) WAITING_TEXT else "重新获取下载地址失败：${errorText(r)}",
                            ) else it
                        } }
                        if (waiting) persistNow()
                    }
                    return@launch
                }
            }
            val destination = storage.prepare(id)
            val base = urls.resolved?.let { entry.withResolved(it) } ?: entry
            // 清掉上次失败的错误文案，否则成功路径沿用旧 entry 会把 error 带进完成态；进度种子保留。
            val fresh = base.copy(transfer = base.transfer.copy(status = CacheStatus.Queued, speedBps = 0L), error = null)
            if (urls.resolved != null) {
                withContext(uiDispatcher) {
                    if (tokens[id] === token) { mutable.update { list -> list.map { if (it.id == id) fresh else it } }; persistNow() }
                }
                if (storage.readDanmaku(id) == null) saveDanmaku(id, fresh.cid, fresh.durationSec)
            }
            val request = CacheDownloadRequest(fresh, urls.videoUrl, urls.audioUrl, destination, urls.videoFallbacks, urls.audioFallbacks)
            run(request, token)
        }
        jobs[id] = job
        job.start()
        if (entry.cid > 0L && storage.readDanmaku(id) == null) saveDanmaku(id, entry.cid, entry.durationSec)
        return true
    }

    private fun CachedVideo.withResolved(r: CacheResolvedVideo) = copy(
        video = video.copy(aid = r.aid, cid = r.cid, durationSec = r.durationSec, title = r.title.ifBlank { title },
            cover = r.cover.ifBlank { cover }, ownerName = r.ownerName.ifBlank { ownerName }, ownerMid = r.ownerMid),
        files = files.copy(qualityId = r.qualityId, qualityLabel = r.qualityLabel),
    )

    /**
     * 批量重试所有失败项（冷启动 WiFi 自动恢复用）。返回实际发起重试的数量。
     * 用户手动暂停的不算失败，不会被自动继续。
     * 逐项走 [retry]，因此同样受"必须已注入解析器 / 条目处于 Failed"约束。
     */
    fun retryAllFailed(): Int {
        if (closed || retryResolver == null) return 0
        // 先快照 id：retry 会立即改变条目状态，边遍历边改会漏项。
        val failedIds = items.filter { it.status == CacheStatus.Failed }.map { it.id }
        var started = 0
        for (id in failedIds) if (retry(id)) started++
        return started
    }

    private fun errorText(result: Outcome.Failure) = when (val e = result.error) {
        is AppError.Network -> e.message
        is AppError.Unknown -> e.message
        is AppError.Parsing -> e.message
        is AppError.RiskControl -> e.message
        AppError.LoginExpired -> "请先登录"
    }

    fun delete(id: String) {
        if (!loaded) deletedDuringLoad += id
        tokens.remove(id)
        jobs.remove(id)?.cancel()
        storage.delete(id)
        mutable.update { it.filterNot { entry -> entry.id == id } }
        persistNow()
    }
    fun close() {
        closed = true
        loadJob?.cancel()
        tokens.clear()
        jobs.values.forEach { it.cancel() }
        jobs.clear()
    }
    /** 每次入队只自动重试一次：直链过期或节点抽风时换新直链再下，仍失败才留给用户手动重试。 */
    private val autoRetried = ConcurrentHashMap.newKeySet<String>()

    private suspend fun run(request: CacheDownloadRequest, token: Any) {
        val id = request.initial.id
        val current = { !closed && tokens[id] === token }
        try {
            // 同时最多 MAX_PARALLEL_CACHE_DOWNLOADS 个在下载，其余保持「排队中」等空位。
            slots.withPermit {
                runner.run(request, current, { tokens[id] == null || tokens[id] === token },
                    publish = { entry -> withContext(uiDispatcher) {
                        if (current()) mutable.update { list -> list.map { if (it.id == id) entry else it } }
                    } }, persist = { withContext(uiDispatcher) { if (current()) persistNow() } })
            }
            val failed = current() && items.firstOrNull { it.id == id }?.status == CacheStatus.Failed
            if (failed && retryResolver != null && autoRetried.add(id)) withContext(uiDispatcher) { retry(id) }
        } finally {
            tokens.remove(id, token)
            currentCoroutineContext()[Job]?.let { jobs.remove(id, it) }
        }
    }
    private fun persistNow() { if (loaded) storage.write(items) }
}

private const val WAITING_TEXT = "等待网络，联网后自动开始"
