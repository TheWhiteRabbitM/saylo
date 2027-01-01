package io.paritytech.polkadotapp.feature_chats_impl.domain.telegram

import java.io.Closeable
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.concurrent.thread

/** Answers over a real connection, so what is tested is what would travel. */
class FakeTelegram : Closeable {
    class Request(val method: String, val body: String)

    /** Returns the HTTP code and the body, or null to hang up without answering. */
    var answer: (Request) -> Pair<Int, String>? = { 200 to """{"ok":true,"result":true}""" }

    val requests = CopyOnWriteArrayList<Request>()

    private val server = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))

    val url = "http://127.0.0.1:${server.localPort}"

    init {
        thread(isDaemon = true) {
            while (!server.isClosed) {
                val socket = runCatching { server.accept() }.getOrNull() ?: break
                thread(isDaemon = true) { socket.use(::serve) }
            }
        }
    }

    private fun serve(socket: Socket) {
        val input = socket.getInputStream()
        val head = StringBuilder()
        while (!head.endsWith("\r\n\r\n")) {
            val next = input.read()
            if (next < 0) return
            head.append(next.toChar())
        }
        val length = head.lines().first { it.startsWith("Content-Length:", ignoreCase = true) }.substringAfter(':').trim().toInt()
        val body = ByteArray(length)
        var read = 0
        while (read < length) read += input.read(body, read, length - read)

        val request = Request(method = head.lines().first().split(' ')[1].substringAfterLast('/'), body = body.decodeToString())
        requests += request

        val (code, text) = answer(request) ?: return
        val bytes = text.encodeToByteArray()
        socket.getOutputStream().apply {
            write("HTTP/1.1 $code X\r\nContent-Type: application/json\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n".encodeToByteArray())
            write(bytes)
            flush()
        }
    }

    override fun close() = server.close()
}
