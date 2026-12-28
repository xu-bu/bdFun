package com.aritxonly.bdfun.infra.cast

import com.aritxonly.bdfun.core.common.Outcome
import com.aritxonly.bdfun.core.domain.cast.NvaFrame
import com.aritxonly.bdfun.core.domain.cast.encodeNvaCommand
import com.aritxonly.bdfun.core.domain.cast.encodeNvaReply
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetAddress
import java.net.ServerSocket
import java.util.UUID

/** 用本机假电视走真实 TCP，锁定握手、回执、断开这些电视端依赖的行为。报文为按协议构造，非抓包。 */
class NvaClientTest {
    private val client = NvaClient()

    @After fun tearDown() = client.close()

    @Test fun `握手报文带会话、客户端标识和目标地址`() = withTv { tv ->
        val lines = tv.handshakeRequest.split("\r\n")
        val headers = lines.drop(1).filter { ": " in it }.associate { it.substringBefore(": ") to it.substringAfter(": ") }
        assertEquals("SETUP /projection NVA/1.0", lines.first())
        assertEquals("1", headers["NvaVersion"])
        assertEquals("${tv.host}:${tv.port}", headers["Host"])
        assertEquals(headers["Session"], UUID.fromString(headers["Session"]).toString())
        assertTrue(headers.getValue("UUID").matches(Regex("Y[0-9A-Z]{35}")))
    }

    @Test fun `电视拒绝握手时返回原因且不能再发指令`() = runBlocking {
        FakeTv("NVA/1.0 403 Forbidden\r\n\r\n").use { tv ->
            val result = client.connect(tv.host, tv.port)
            assertTrue((result as Outcome.Failure).error.toString().contains("403 Forbidden"))
            assertTrue(client.sendCommand("Play") is Outcome.Failure)
        }
    }

    @Test fun `电视握手前挂断算连接失败`() = runBlocking {
        FakeTv(handshakeReply = null).use { tv ->
            assertTrue(client.connect(tv.host, tv.port) is Outcome.Failure)
        }
    }

    @Test fun `电视接了连接却不回应时超时失败，不会一直等`() = runBlocking {
        FakeTv(handshakeReply = "").use { tv ->
            val result = withTimeout(2_000) { NvaClient(handshakeTimeoutMs = 200).connect(tv.host, tv.port) }
            assertTrue((result as Outcome.Failure).error.toString().contains("没有响应"))
        }
    }

    @Test fun `与握手响应同包到达的首帧不丢`() = runBlocking {
        FakeTv(gluedFrame = ping(5)).use { tv ->
            assertTrue(client.connect(tv.host, tv.port) is Outcome.Success)
            assertEquals(NvaFrame.Reply(5, null), tv.nextFrame())
        }
    }

    @Test fun `握手超时只管握手，连上后电视安静多久都不断开`() = runBlocking {
        FakeTv().use { tv ->
            NvaClient(handshakeTimeoutMs = 100).run {
                assertTrue(connect(tv.host, tv.port) is Outcome.Success)
                assertNull(withTimeoutOrNull(400) { disconnected.first() })
                assertTrue(sendCommand("Pause") is Outcome.Success)
                close()
            }
        }
    }

    @Test fun `端口没有服务时返回失败而不是抛异常`() = runBlocking {
        val loopback = InetAddress.getLoopbackAddress()
        val unusedPort = ServerSocket(0, 1, loopback).use { it.localPort }
        assertTrue(client.connect(loopback.hostAddress!!, unusedPort) is Outcome.Failure)
    }

    @Test fun `未连接时发指令直接失败`() = runBlocking {
        assertTrue(client.sendCommand("Pause") is Outcome.Failure)
    }

    @Test fun `指令序号从 1 递增并原样携带 JSON`() = withTv { tv ->
        client.sendCommand("Play", """{"title":"测试"}""")
        client.sendCommand("Pause")
        assertEquals(NvaFrame.Command(1, "Play", """{"title":"测试"}"""), tv.nextFrame())
        assertEquals(NvaFrame.Command(2, "Pause", null), tv.nextFrame())
    }

    @Test fun `已连接时再次连接复用原连接`() = withTv { tv ->
        client.sendCommand("Play")
        assertTrue(client.connect(tv.host, tv.port) is Outcome.Success)
        client.sendCommand("Pause")
        assertEquals(1, (tv.nextFrame() as NvaFrame.Command).seq)
        assertEquals(2, (tv.nextFrame() as NvaFrame.Command).seq)
    }

    @Test fun `ping 要回执但不上报给上层`() = withTv { tv ->
        val pushed = nextOf(client.tvFrames)
        tv.send(ping(7))
        tv.send(encodeNvaCommand(8, "OnPlayState", """{"playState":4}"""))
        assertEquals(NvaFrame.Reply(7, null), tv.nextFrame())
        assertEquals(NvaFrame.Reply(8, null), tv.nextFrame())
        assertEquals(NvaFrame.Command(8, "OnPlayState", """{"playState":4}"""), pushed.await())
    }

    @Test fun `被拆成两个包的指令拼好后才回执和上报`() = withTv { tv ->
        val pushed = nextOf(client.tvFrames)
        val frame = encodeNvaCommand(3, "OnProgress", """{"position":12}""")
        tv.send(frame.copyOfRange(0, 10))
        assertNull(withTimeoutOrNull(100) { pushed.join() })
        tv.send(frame.copyOfRange(10, frame.size))
        assertEquals(NvaFrame.Reply(3, null), tv.nextFrame())
        assertEquals(NvaFrame.Command(3, "OnProgress", """{"position":12}"""), pushed.await())
    }

    @Test fun `电视对指令的回复交给 replies 且不再回执`() = withTv { tv ->
        val reply = nextOf(client.replies)
        tv.send(encodeNvaReply(1, """{"code":-1}"""))
        tv.send(ping(9))
        assertEquals(NvaFrame.Reply(1, """{"code":-1}"""), reply.await())
        assertEquals(NvaFrame.Reply(9, null), tv.nextFrame())
    }

    @Test fun `电视断开会通知上层且之后发指令失败`() = withTv { tv ->
        val lost = nextOf(client.disconnected)
        tv.hangUp()
        assertEquals("投屏连接已断开", lost.await())
        assertTrue(client.sendCommand("Pause") is Outcome.Failure)
    }

    @Test fun `主动关闭不当成意外断开且可重复调用`() = withTv { tv ->
        val lost = nextOf(client.disconnected)
        client.close()
        client.close()
        assertNull(tv.nextFrame())
        assertNull(withTimeoutOrNull(200) { lost.join() })
        lost.cancel()
    }

    @Test fun `停止投屏先发 Stop 再断开`() = withTv { tv ->
        client.stopAndClose()
        assertEquals("Stop", (tv.nextFrame() as NvaFrame.Command).name)
        assertNull(tv.nextFrame())
    }

    private fun withTv(block: suspend CoroutineScope.(FakeTv) -> Unit) = runBlocking {
        FakeTv().use { tv ->
            val connected = client.connect(tv.host, tv.port)
            assertTrue("$connected", connected is Outcome.Success)
            withTimeout(5_000) { block(tv) }
        }
    }

    /** 先订阅再触发：这些 SharedFlow 没有 replay，晚订阅会漏事件。 */
    private fun <T> CoroutineScope.nextOf(flow: SharedFlow<T>) = async(start = CoroutineStart.UNDISPATCHED) { flow.first() }

    private fun ping(seq: Int) = byteArrayOf(0xe4.toByte(), 0, 0, 0, 0, seq.toByte())
}
