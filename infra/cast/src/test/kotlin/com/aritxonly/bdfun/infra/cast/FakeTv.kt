package com.aritxonly.bdfun.infra.cast

import com.aritxonly.bdfun.core.domain.cast.NvaFrame
import com.aritxonly.bdfun.core.domain.cast.NvaFrameDecoder
import java.io.Closeable
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit

/**
 * 本机回环上的假电视：真实 TCP，不联网。握手原文由 [handshakeReply] 决定，null 表示直接挂断，空串表示一直不回应；
 * [gluedFrame] 与握手响应在同一次写出里发送。
 * 所有读取都有超时，出错时测试失败而不是卡住。
 */
internal class FakeTv(
    private val handshakeReply: String? = "NVA/1.0 200 OK\r\n\r\n",
    private val gluedFrame: ByteArray = ByteArray(0),
) : Closeable {
    private val server = ServerSocket(0, 1, InetAddress.getLoopbackAddress()).apply { soTimeout = TIMEOUT_MS }
    private val connection = CompletableFuture<Pair<Socket, String>>()
    private val decoder = NvaFrameDecoder()
    private val pending = ArrayDeque<NvaFrame>()

    val host: String = server.inetAddress.hostAddress!!
    val port: Int = server.localPort

    init {
        Thread {
            runCatching {
                val socket = server.accept().apply { soTimeout = TIMEOUT_MS; tcpNoDelay = true }
                val request = StringBuilder()
                while (!request.endsWith("\r\n\r\n")) {
                    val c = socket.getInputStream().read()
                    if (c < 0) break
                    request.append(c.toChar())
                }
                if (handshakeReply == null) socket.close()
                else socket.getOutputStream().write(handshakeReply.toByteArray() + gluedFrame)
                socket to request.toString()
            }.fold(connection::complete, connection::completeExceptionally)
        }.apply { isDaemon = true }.start()
    }

    private val socket get() = connection.get(TIMEOUT_MS.toLong(), TimeUnit.MILLISECONDS).first

    /** 客户端发来的 SETUP 原文。 */
    val handshakeRequest get() = connection.get(TIMEOUT_MS.toLong(), TimeUnit.MILLISECONDS).second

    fun send(bytes: ByteArray) = socket.getOutputStream().run { write(bytes); flush() }

    /** 下一帧；客户端已断开时返回 null。 */
    fun nextFrame(): NvaFrame? {
        val buffer = ByteArray(1024)
        while (pending.isEmpty()) {
            val n = socket.getInputStream().read(buffer)
            if (n < 0) return null
            pending += decoder.feed(buffer.copyOf(n))
        }
        return pending.removeFirst()
    }

    fun hangUp() = socket.close()

    override fun close() {
        server.close()
        if (connection.isDone) runCatching { socket.close() }
    }

    private companion object { const val TIMEOUT_MS = 3_000 }
}
