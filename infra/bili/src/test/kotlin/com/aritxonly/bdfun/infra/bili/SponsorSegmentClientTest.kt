package com.aritxonly.bdfun.infra.bili

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * 样本来源：2026-12-28 匿名请求 `https://bsb.prts.cc/api/skipSegments/2ce1`（BV1oj2LzzEXg 的哈希前缀），
 * 只保留 3 个视频，并省去 description/locked/videoDuration/votes。
 */
class SponsorSegmentClientTest {
    private val bvid = "BV1oj2LzzEXg"
    private val sample = """
        [{"segments":[
            {"UUID":"000a9b68","actionType":"skip","category":"preview","cid":"27101626936","segment":[0,27.75]},
            {"UUID":"0532d3df","actionType":"poi","category":"poi_highlight","cid":"27101626936","segment":[35.712,35.712]}
          ],"videoID":"BV1TRz7YqEv6"},
         {"segments":[{"UUID":"788db338","actionType":"full","category":"sponsor","cid":"38263522424","segment":[0,0]}],
          "videoID":"BV1Qf5t6qE2c"},
         {"segments":[{"UUID":"own","actionType":"skip","category":"sponsor","segment":[262.668,294.533]}],
          "videoID":"BV1oj2LzzEXg"}]
    """.trimIndent()
    private val servers = listOf("https://first.example", "https://second.example")
    private val requests = java.util.concurrent.CopyOnWriteArrayList<Request>()

    private fun client(respond: (Request) -> Response) = SponsorSegmentClient(
        OkHttpClient.Builder().addInterceptor { requests += it.request(); respond(it.request()) }.build(), { _, _ -> }, servers,
    )

    private fun reply(request: Request, code: Int, body: String, type: String = "application/json"): Response =
        Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(code).message("test")
            .header("Content-Type", type).body(body.toResponseBody(type.toMediaType())).build()

    private fun hosts() = requests.map { it.url.host }

    @Test fun picksOnlyTheCurrentVideoAndNeverSendsItsId() = runBlocking {
        val segment = client { reply(it, 200, sample) }.load(bvid).single()
        assertEquals(262_668L to 294_533L, segment.startMs to segment.endMs)
        assertEquals("sponsor", segment.category)
        assertEquals("https://first.example/api/skipSegments/2ce1", requests.single().url.toString())
        assertFalse(requests.single().headers.toString().contains(bvid))
    }

    @Test fun nonSkipActionsAreIgnored() = runBlocking {
        val body = """[{"videoID":"$bvid","segments":[{"actionType":"mute","category":"sponsor","segment":[1,2]}]}]"""
        assertTrue(client { reply(it, 200, body) }.load(bvid).isEmpty())
    }

    @Test fun brokenFirstNodeFallsBackToTheSecond() = runBlocking {
        val failures = listOf<(Request) -> Response>(
            { reply(it, 503, "") },
            { reply(it, 200, "Service unavailable", "text/plain") },
            // 原 bsbsb.top 停服后的表现：nginx 404 网页。
            { reply(it, 404, "<html>404 Not Found</html>", "text/html") },
            { throw IOException("offline") },
        )
        failures.forEach { failure ->
            requests.clear()
            val client = client { if (it.url.host == "first.example") failure(it) else reply(it, 200, sample) }
            assertEquals(1, client.load(bvid).size)
            assertEquals(listOf("first.example", "second.example"), hosts())
        }
    }

    @Test fun emptyResultsAreFinalAndCached() = runBlocking {
        listOf<(Request) -> Response>({ reply(it, 200, "[]") }, { reply(it, 404, "Not Found", "text/plain") }).forEach { empty ->
            requests.clear()
            val client = client(empty)
            repeat(2) { assertTrue(client.load(bvid).isEmpty()) }
            assertEquals(listOf("first.example"), hosts())
        }
    }

    @Test fun totalFailureIsReportedAndRetriedNextTime() = runBlocking {
        var online = false
        val client = client { if (online) reply(it, 200, sample) else throw IOException("offline") }
        try { client.load(bvid); fail("应抛出失败") } catch (_: IOException) { }
        online = true
        assertEquals(1, client.load(bvid).size)
    }

    @Test fun leavingThePageDoesNotTryTheNextNode() = runBlocking {
        val started = CountDownLatch(1)
        val release = CountDownLatch(1)
        val client = client { started.countDown(); release.await(5, TimeUnit.SECONDS); throw IOException("canceled") }
        val job = launch(Dispatchers.Default) { client.load(bvid) }
        assertTrue(started.await(5, TimeUnit.SECONDS))
        job.cancel()
        release.countDown()
        job.join()
        assertTrue(job.isCancelled)
        assertEquals(listOf("first.example"), hosts())
    }

    @Test fun blankIdSendsNothing() = runBlocking {
        assertTrue(client { reply(it, 200, sample) }.load("").isEmpty())
        assertTrue(requests.isEmpty())
    }
}
