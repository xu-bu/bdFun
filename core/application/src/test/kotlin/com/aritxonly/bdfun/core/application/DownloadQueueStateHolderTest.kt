package com.aritxonly.bdfun.core.application

import com.aritxonly.bdfun.core.common.*
import com.aritxonly.bdfun.core.model.cache.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.junit.Assert.*
import org.junit.Test

class DownloadQueueStateHolderTest {
    @Test fun requiresInitializationAndAudioAndRejectsDuplicateActiveOrCompletedEntries() = runBlocking {
        val files = CacheFilesFake(); val transfer = CacheTransferFake(files).apply { gate = CompletableDeferred() }
        val queue = cacheQueue(files, transfer)
        assertFalse(queue.enqueue(cacheDetail(), cacheQuality(), 7, "audio", 12))
        queue.initialize()
        assertFalse(queue.enqueue(cacheDetail(), cacheQuality(), 7, null, 12))
        assertFalse(queue.enqueue(cacheDetail(), cacheQuality(), 7, "  ", 12))
        assertTrue(queue.enqueue(cacheDetail(), cacheQuality(), 7, "audio", 12))
        assertTrue(queue.hasActive()); assertFalse(queue.enqueue(cacheDetail(), cacheQuality(), 7, "audio", 12))
        transfer.gate!!.complete(Unit)
        assertEquals(CacheStatus.Completed, queue.items.single().status)
        assertFalse(queue.hasActive()); assertFalse(queue.enqueue(cacheDetail(), cacheQuality(), 7, "audio", 12))
        queue.close()
    }
    @Test fun transfersVideoThenAudioAndPublishesActualFinalFilesAndBytes() = runBlocking {
        val files = CacheFilesFake(); val transfer = CacheTransferFake(files); var starts = 0
        val queue = cacheQueue(files, transfer, start = { starts++ }); queue.initialize()
        assertTrue(queue.enqueue(cacheDetail(), cacheQuality(), 7, "audio", 12))
        val entry = queue.items.single()
        assertEquals("BV1234567890_7_80", entry.id); assertEquals(1, starts)
        assertEquals(listOf("HEAD:video", "HEAD:audio", "GET:video", "GET:audio", "COVER:https://cover"), transfer.calls)
        assertEquals(CacheTransferState(1f, 120, 120, CacheStatus.Completed), entry.transfer)
        assertEquals("${entry.id}/video.m4s", entry.videoPath); assertEquals("${entry.id}/audio.m4s", entry.audioPath)
        assertEquals("${entry.id}/cover.jpg", entry.coverPath)
        assertTrue(files.written.any { it.single().status == CacheStatus.Queued })
        assertEquals(CacheStatus.Completed, files.written.last().single().status)
        queue.close()
    }
    @Test fun failedTransferRetainsPublishedProgressAndCanRetry() = runBlocking {
        val files = CacheFilesFake(); val transfer = CacheTransferFake(files).apply { result = Outcome.Failure(AppError.Network("offline")) }
        val queue = cacheQueue(files, transfer); queue.initialize(); queue.enqueue(cacheDetail(), cacheQuality(), 7, "audio", 12)
        val failed = queue.items.single()
        assertEquals(CacheStatus.Failed, failed.status); assertEquals("offline", failed.error)
        assertEquals(100L, failed.bytes); assertEquals(120L, failed.totalBytes)
        // 失败保留 video.part 供续传；audio 尚未开始所以没有 .part。
        assertEquals(100L, files.sizes["${failed.id}/video.part"])
        assertFalse(files.sizes.containsKey("${failed.id}/audio.part"))
        assertNull(queue.findPlayable(failed.bvid, 7))
        transfer.result = null; assertTrue(queue.enqueue(cacheDetail(), cacheQuality(), 7, "audio", 12))
        assertEquals(CacheStatus.Completed, queue.items.single().status); queue.close()
    }
    @Test fun retryResolvesFreshUrlsAndCompletesFailedEntry() = runBlocking {
        val files = CacheFilesFake()
        val transfer = CacheTransferFake(files).apply { result = Outcome.Failure(AppError.Network("timeout")) }
        val queue = cacheQueue(files, transfer); queue.initialize()
        assertTrue(queue.enqueue(cacheDetail(), cacheQuality(), 7, "audio", 12))
        assertEquals(CacheStatus.Failed, queue.items.single().status)

        // 未注入解析器时不可重试
        assertFalse(queue.retry(queue.items.single().id))

        var resolvedCover: String? = null
        queue.setRetryResolver { entry ->
            resolvedCover = entry.cover
            Outcome.Success(CacheRetryUrls("video", "audio"))
        }
        transfer.result = null
        assertTrue(queue.retry(queue.items.single().id))
        // Unconfined 下重试协程同步跑完
        val after = queue.items.single()
        assertEquals(CacheStatus.Completed, after.status)
        assertNull(after.error)
        assertEquals("https://cover", resolvedCover)
        assertTrue(transfer.calls.contains("GET:video"))
        queue.close()
    }

    @Test fun retryResumesVideoFromPartialBytes() = runBlocking {
        val files = CacheFilesFake()
        var firstAttempt = true
        val transfer = object : CacheTransferFake(files) {
            override suspend fun download(url: String, target: String, resumeFrom: Long,
                onBytes: suspend (Long) -> Unit): Outcome<Long> {
                calls += "GET:$url"; resumeCalls += "$url@$resumeFrom"; gate?.await()
                if (firstAttempt && url == "video") {
                    firstAttempt = false
                    storage.sizes[target] = 40; clock += 220; onBytes(40)
                    return Outcome.Failure(AppError.Network("cut"))
                }
                val bytes = (if (url == "video") 100L else 20L) - resumeFrom
                storage.sizes[target] = resumeFrom + bytes; clock += 220; onBytes(resumeFrom + bytes)
                return Outcome.Success(resumeFrom + bytes)
            }
        }
        val queue = cacheQueue(files, transfer); queue.initialize()
        queue.enqueue(cacheDetail(), cacheQuality(), 7, "audio", 12)
        val id = queue.items.single().id
        assertEquals(CacheStatus.Failed, queue.items.single().status)
        assertEquals(40L, files.sizes["$id/video.part"])
        assertEquals(40L, queue.items.single().bytes)

        queue.setRetryResolver { Outcome.Success(CacheRetryUrls("video", "audio")) }
        assertTrue(queue.retry(id))
        val after = queue.items.single()
        assertEquals(CacheStatus.Completed, after.status)
        assertTrue(transfer.resumeCalls.contains("video@40"))
        assertTrue(transfer.resumeCalls.contains("audio@0"))
        assertEquals(120L, after.bytes)
        queue.close()
    }

    @Test fun retrySkipsTrackAlreadyCommittedBeforeFailure() = runBlocking {
        val files = CacheFilesFake()
        var failAudio = true
        val transfer = object : CacheTransferFake(files) {
            override suspend fun download(url: String, target: String, resumeFrom: Long,
                onBytes: suspend (Long) -> Unit): Outcome<Long> {
                calls += "GET:$url"; resumeCalls += "$url@$resumeFrom"; gate?.await()
                if (failAudio && url == "audio") return Outcome.Failure(AppError.Network("offline"))
                val bytes = (if (url == "video") 100L else 20L) - resumeFrom
                storage.sizes[target] = resumeFrom + bytes; clock += 220; onBytes(resumeFrom + bytes)
                return Outcome.Success(resumeFrom + bytes)
            }
        }
        val queue = cacheQueue(files, transfer); queue.initialize()
        queue.enqueue(cacheDetail(), cacheQuality(), 7, "audio", 12)
        val id = queue.items.single().id
        assertEquals(CacheStatus.Failed, queue.items.single().status)
        assertEquals(100L, files.sizes["$id/video.m4s"])
        assertFalse(files.sizes.containsKey("$id/audio.part"))
        val videoGets = transfer.calls.count { it == "GET:video" }

        failAudio = false
        queue.setRetryResolver { Outcome.Success(CacheRetryUrls("video", "audio")) }
        assertTrue(queue.retry(id))
        assertEquals(CacheStatus.Completed, queue.items.single().status)
        assertEquals(videoGets, transfer.calls.count { it == "GET:video" })
        assertEquals(2, transfer.calls.count { it == "GET:audio" })
        queue.close()
    }

    @Test fun retryResolverFailureWritesErrorBackAndStaysFailed() = runBlocking {
        val files = CacheFilesFake()
        val transfer = CacheTransferFake(files).apply { result = Outcome.Failure(AppError.Network("timeout")) }
        val queue = cacheQueue(files, transfer); queue.initialize()
        assertTrue(queue.enqueue(cacheDetail(), cacheQuality(), 7, "audio", 12))
        val id = queue.items.single().id
        assertEquals(CacheStatus.Failed, queue.items.single().status)
        queue.setRetryResolver { Outcome.Failure(AppError.Network("登录失效")) }
        assertTrue(queue.retry(id))
        val after = queue.items.single()
        assertEquals(CacheStatus.Failed, after.status)
        assertTrue(after.error!!.contains("登录失效"))
        queue.close()
    }

    @Test fun retryIgnoresNonFailedEntries() = runBlocking {
        val files = CacheFilesFake(); val transfer = CacheTransferFake(files).apply { gate = CompletableDeferred() }
        val queue = cacheQueue(files, transfer); queue.initialize()
        queue.enqueue(cacheDetail(), cacheQuality(), 7, "audio", 12)
        queue.setRetryResolver { Outcome.Success(CacheRetryUrls("video", "audio")) }
        // 正在下载，不是 Failed，retry 应拒绝
        assertFalse(queue.retry(queue.items.single().id))
        queue.close()
    }

    @Test fun cdnNodeMissingFileFallsBackToOriginalUrl() = runBlocking {
        // CDN 替换后的节点没有这个文件（404）：改用原始地址，从已下的部分接着下。
        val files = CacheFilesFake()
        val transfer = object : CacheTransferFake(files) {
            override suspend fun download(url: String, target: String, resumeFrom: Long,
                onBytes: suspend (Long) -> Unit): Outcome<Long> {
                calls += "GET:$url"; resumeCalls += "$url@$resumeFrom"
                if (url == "video" || url == "audio") return Outcome.Failure(AppError.Network("HTTP 404"))
                val bytes = if (url == "rawvideo") 100L else 20L
                storage.sizes[target] = bytes; clock += 220; onBytes(bytes)
                return Outcome.Success(bytes)
            }
        }
        val queue = cacheQueue(files, transfer); queue.initialize()
        assertTrue(queue.enqueue(cacheDetail(), cacheQuality().copy(rawVideoUrl = "rawvideo"), 7, "audio", 12,
            audioFallbacks = listOf("rawaudio")))
        assertEquals(CacheStatus.Completed, queue.items.single().status)
        assertTrue(transfer.calls.containsAll(listOf("GET:video", "GET:rawvideo", "GET:audio", "GET:rawaudio")))
        queue.close()
    }

    @Test fun backupNodesAreTriedBeforeOriginalUrl() = runBlocking {
        val files = CacheFilesFake()
        val transfer = object : CacheTransferFake(files) {
            override suspend fun download(url: String, target: String, resumeFrom: Long,
                onBytes: suspend (Long) -> Unit): Outcome<Long> {
                calls += "GET:$url"
                if (url == "video") return Outcome.Failure(AppError.Network("HTTP 404"))
                val bytes = if (url.contains("video")) 100L else 20L
                storage.sizes[target] = bytes; clock += 220; onBytes(bytes)
                return Outcome.Success(bytes)
            }
        }
        val queue = cacheQueue(files, transfer); queue.initialize()
        queue.enqueue(cacheDetail(), cacheQuality().copy(rawVideoUrl = "rawvideo", backupVideoUrls = listOf("backupvideo")),
            7, "audio", 12)
        assertEquals(CacheStatus.Completed, queue.items.single().status)
        // 备用节点成功后不再走原始地址。
        assertEquals(listOf("GET:video", "GET:backupvideo"), transfer.calls.filter { it.contains("video") && it.startsWith("GET") })
        queue.close()
    }

    @Test fun atMostTwoDownloadsRunAtOnce() = runBlocking {
        val files = CacheFilesFake(); val transfer = CacheTransferFake(files).apply { gate = CompletableDeferred() }
        val queue = cacheQueue(files, transfer); queue.initialize()
        for (cid in 7L..9L) assertTrue(queue.enqueue(cacheDetail(), cacheQuality(), cid, "audio", 12))
        assertEquals(MAX_PARALLEL_CACHE_DOWNLOADS, transfer.calls.count { it == "GET:video" })
        assertEquals(CacheStatus.Queued, queue.items.last().status)
        transfer.gate!!.complete(Unit)
        assertTrue(queue.items.all { it.status == CacheStatus.Completed })
        queue.close()
    }

    @Test fun waitingEntryResolvesWhenOnlineAndKeepsWaitingOnFailure() = runBlocking {
        val files = CacheFilesFake(); val transfer = CacheTransferFake(files)
        val queue = cacheQueue(files, transfer); queue.initialize()
        val info = CacheVideoInfo("BV1234567890", 3, 0, "title", "https://cover", "owner", 5, 12)
        assertTrue(queue.enqueueWaiting(info))
        assertFalse(queue.enqueueWaiting(info)) // 同一视频不重复占位
        assertEquals(CacheStatus.Waiting, queue.items.single().status)
        assertFalse(queue.hasActive())
        assertEquals(CacheStatus.Waiting, files.written.last().single().status)
        // 还是没网：解析失败回到等待网络，不变成失败。
        var online = false
        queue.setRetryResolver {
            if (!online) Outcome.Failure(AppError.Network("offline"))
            else Outcome.Success(CacheRetryUrls("video", "audio",
                resolved = CacheResolvedVideo(3, 7, 12, "title", "https://cover", "owner", 5, 80, "1080P")))
        }
        assertEquals(1, queue.retryWaiting())
        assertEquals(CacheStatus.Waiting, queue.items.single().status)
        // 联网：拿到 cid/清晰度后下载完成，可按 cid 找到离线播放。
        online = true
        assertEquals(1, queue.retryWaiting())
        val done = queue.items.single()
        assertEquals(CacheStatus.Completed, done.status)
        assertEquals(7L, done.cid); assertEquals("1080P", done.qualityLabel)
        assertNotNull(queue.findPlayable("BV1234567890", 7))
        // 已有这个视频的缓存：列表再点缓存不会重复下载。
        assertFalse(queue.enqueue(cacheDetail(), cacheQuality(), 7, "audio", 12))
        queue.close()
    }

    @Test fun failedDownloadRetriesOnceWithFreshUrlsAutomatically() = runBlocking {
        val files = CacheFilesFake()
        val transfer = CacheTransferFake(files).apply { result = Outcome.Failure(AppError.Network("HTTP 404")) }
        val queue = cacheQueue(files, transfer); queue.initialize()
        var resolved = 0
        queue.setRetryResolver { resolved++; transfer.result = null; Outcome.Success(CacheRetryUrls("video", "audio")) }
        assertTrue(queue.enqueue(cacheDetail(), cacheQuality(), 7, "audio", 12))
        // 不用用户手动点重试：自动换新直链重下一次就完成了。
        assertEquals(1, resolved)
        assertEquals(CacheStatus.Completed, queue.items.single().status)
        queue.close()
    }

    @Test fun automaticRetryHappensOnlyOnce() = runBlocking {
        val files = CacheFilesFake()
        val transfer = CacheTransferFake(files).apply { result = Outcome.Failure(AppError.Network("HTTP 404")) }
        val queue = cacheQueue(files, transfer); queue.initialize()
        var resolved = 0
        queue.setRetryResolver { resolved++; Outcome.Success(CacheRetryUrls("video", "audio")) }
        queue.enqueue(cacheDetail(), cacheQuality(), 7, "audio", 12)
        assertEquals(1, resolved)
        assertEquals(CacheStatus.Failed, queue.items.single().status)
        queue.close()
    }

    @Test fun pauseKeepsPartialAndResumeContinuesFromIt() = runBlocking {
        val files = CacheFilesFake(); val transfer = CacheTransferFake(files).apply { gate = CompletableDeferred() }
        val queue = cacheQueue(files, transfer); queue.initialize()
        queue.enqueue(cacheDetail(), cacheQuality(), 7, "audio", 12)
        val id = queue.items.single().id
        files.sizes["$id/video.part"] = 40
        assertTrue(queue.pause(id))
        transfer.gate!!.complete(Unit)
        // 暂停：状态停在 Paused、不再算活跃任务，.part 保留（删除才清）。
        assertEquals(CacheStatus.Paused, queue.items.single().status)
        assertFalse(queue.hasActive())
        assertEquals(40L, files.sizes["$id/video.part"])
        assertFalse(files.events.any { it.startsWith("partials:") })
        assertEquals(CacheStatus.Paused, files.written.last().single().status)
        // 自动重试只管失败项，不替用户继续。
        queue.setRetryResolver { Outcome.Success(CacheRetryUrls("video", "audio")) }
        assertEquals(0, queue.retryAllFailed())
        assertEquals(CacheStatus.Paused, queue.items.single().status)
        // 继续：从 40 字节断点续传并完成。
        transfer.gate = null
        assertTrue(queue.retry(id))
        assertEquals(CacheStatus.Completed, queue.items.single().status)
        assertTrue(transfer.resumeCalls.contains("video@40"))
        queue.close()
    }

    @Test fun pauseIgnoresFinishedAndFailedEntries() = runBlocking {
        val files = CacheFilesFake().apply {
            restored = listOf(cacheEntry(CacheStatus.Completed, "done"), cacheEntry(CacheStatus.Failed, "bad"))
        }
        val queue = cacheQueue(files, CacheTransferFake(files)); queue.initialize()
        assertFalse(queue.pause("done")); assertFalse(queue.pause("bad")); assertFalse(queue.pause("missing"))
        queue.close()
    }

    @Test fun retryAllFailedRetriesOnlyFailedItemsAndReportsCount() = runBlocking {
        val files = CacheFilesFake().apply {
            restored = listOf(
                cacheEntry(status = CacheStatus.Failed, id = "failed_1"),
                cacheEntry(status = CacheStatus.Failed, id = "failed_2"),
                cacheEntry(status = CacheStatus.Completed, id = "done"),
                cacheEntry(status = CacheStatus.Queued, id = "queued"),
            )
        }
        val transfer = CacheTransferFake(files)
        val queue = cacheQueue(files, transfer); queue.initialize()
        withTimeout(5000) { queue.state.first { it.size == 4 } }
        // 未注入解析器：一项都不发起
        assertEquals(0, queue.retryAllFailed())
        assertEquals(4, queue.items.size)

        val resolved = mutableListOf<String>()
        queue.setRetryResolver { entry -> resolved += entry.id; Outcome.Success(CacheRetryUrls("video", "audio")) }
        assertEquals(2, queue.retryAllFailed())
        assertEquals(setOf("failed_1", "failed_2"), resolved.toSet())
        assertEquals(CacheStatus.Completed, queue.items.first { it.id == "failed_1" }.status)
        assertEquals(CacheStatus.Completed, queue.items.first { it.id == "failed_2" }.status)
        assertEquals(CacheStatus.Completed, queue.items.first { it.id == "done" }.status)
        queue.close()
    }

    @Test fun onLoadedRegisteredBeforeLoadCompletesFiresAfterRestore() = runBlocking {
        val entered = java.util.concurrent.CountDownLatch(1); val release = java.util.concurrent.CountDownLatch(1)
        val files = object : CacheFilesFake() {
            override fun read(): List<com.aritxonly.bdfun.core.model.cache.CachedVideo> {
                entered.countDown(); check(release.await(5, java.util.concurrent.TimeUnit.SECONDS))
                return listOf(cacheEntry(status = CacheStatus.Failed, id = "failed"))
            }
        }
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val transfer = CacheTransferFake(files)
        val queue = cacheQueue(files, transfer, scope)
        queue.setOnLoaded {
            queue.setRetryResolver { Outcome.Success(CacheRetryUrls("video", "audio")) }
            queue.retryAllFailed()
        }
        queue.initialize()
        try {
            assertTrue(entered.await(5, java.util.concurrent.TimeUnit.SECONDS))
            release.countDown()
            withTimeout(5000) { queue.state.first { it.any { row -> row.id == "failed" && row.status == CacheStatus.Completed } } }
            assertEquals(CacheStatus.Completed, queue.items.first { it.id == "failed" }.status)
        } finally { release.countDown(); queue.close(); scope.cancel() }
    }

    @Test fun setOnLoadedFiresImmediatelyWhenAlreadyLoaded() = runBlocking {
        val files = CacheFilesFake().apply { restored = listOf(cacheEntry(id = "restored")) }
        val queue = cacheQueue(files, CacheTransferFake(files)); queue.initialize()
        // 恢复项出现在 state里，说明加载协程已跑完并把 loaded 置位。
        withTimeout(5000) { queue.state.first { it.any { row -> row.id == "restored" } } }
        var calls = 0
        queue.setOnLoaded { calls++ }
        assertEquals(1, calls)
        queue.close()
    }

    @Test fun deletionCancelsTaskRemovesFilesAndDoesNotPublishFailureRow() = runBlocking {
        val files = CacheFilesFake(); val transfer = CacheTransferFake(files).apply { gate = CompletableDeferred() }
        val queue = cacheQueue(files, transfer); queue.initialize(); queue.enqueue(cacheDetail(), cacheQuality(), 7, "audio", 12)
        queue.delete(queue.items.single().id); transfer.gate!!.complete(Unit)
        assertTrue(queue.items.isEmpty()); assertFalse(queue.hasActive()); assertTrue(files.sizes.isEmpty())
        assertTrue(files.written.last().isEmpty()); queue.close()
    }
    @Test fun sameIdReplacementSurvivesOldCallbacksCleanupAndFinally() = runBlocking {
        val files = CacheFilesFake(); val oldGate = CompletableDeferred<Unit>(); val newGate = CompletableDeferred<Unit>()
        val running = mutableListOf<Job>()
        val transfer = object : CacheTransferFake(files) {
            override suspend fun download(url: String, target: String, onBytes: suspend (Long) -> Unit): Outcome<Long> =
                download(url, target, 0L, onBytes)
            override suspend fun download(url: String, target: String, resumeFrom: Long,
                onBytes: suspend (Long) -> Unit): Outcome<Long> {
                val ordinal = running.size; running += currentCoroutineContext().job
                storage.sizes[target] = if (ordinal == 0) 1 else 2
                if (ordinal == 0) withContext(NonCancellable) { oldGate.await(); onBytes(1) }
                else { newGate.await(); onBytes(2) }
                return Outcome.Success(2)
            }
        }
        val queue = cacheQueue(files, transfer); queue.initialize(); queue.enqueue(cacheDetail(), cacheQuality(), 7, "audio", 12)
        val id = queue.items.single().id; queue.delete(id)
        queue.enqueue(cacheDetail(), cacheQuality(), 7, "audio", 12)
        assertEquals(2, running.size); oldGate.complete(Unit); running[0].join()
        assertEquals(2L, files.sizes["$id/video.part"])
        assertEquals(CacheStatus.Downloading, queue.items.single().status)
        queue.delete(id); assertTrue(running[1].isCancelled)
        assertTrue(queue.items.isEmpty()); queue.close()
    }
    @Test fun closePreventsNewWorkAndCancelledJobDoesNotBecomeFailure() = runBlocking {
        val files = CacheFilesFake(); val transfer = CacheTransferFake(files).apply { gate = CompletableDeferred() }
        val queue = cacheQueue(files, transfer); queue.initialize(); queue.enqueue(cacheDetail(), cacheQuality(), 7, "audio", 12)
        queue.close(); transfer.gate!!.complete(Unit)
        assertFalse(queue.enqueue(cacheDetail(), cacheQuality(), 8, "audio", 12))
        assertFalse(queue.items.any { it.status == CacheStatus.Failed })
    }

    private val sampleDanmaku = listOf(com.aritxonly.bdfun.core.model.video.DanmakuItem(1_000L, 1, 0xFFFFFF, 25f, "前排"))

    @Test fun cachingAlsoSavesDanmakuForOfflinePlayback() = runBlocking {
        val files = CacheFilesFake(); val transfer = CacheTransferFake(files)
        val queue = cacheQueue(files, transfer); queue.initialize()
        val requested = mutableListOf<Pair<Long, Int>>()
        queue.setDanmakuSource { cid, duration -> requested += cid to duration; sampleDanmaku }
        assertTrue(queue.enqueue(cacheDetail(), cacheQuality(), 7, "audio", 12))
        val entry = queue.items.single()
        assertEquals(listOf(7L to 12), requested)
        assertEquals(sampleDanmaku, queue.danmaku(entry))
        queue.close()
    }

    @Test fun danmakuArrivingAfterDeleteIsNotWritten() = runBlocking {
        val files = CacheFilesFake(); val transfer = CacheTransferFake(files)
        val queue = cacheQueue(files, transfer); queue.initialize()
        val gate = CompletableDeferred<Unit>()
        queue.setDanmakuSource { _, _ -> gate.await(); sampleDanmaku }
        assertTrue(queue.enqueue(cacheDetail(), cacheQuality(), 7, "audio", 12))
        val id = queue.items.single().id
        queue.delete(id); gate.complete(Unit)
        assertNull(files.danmaku[id])
        queue.close()
    }
}
