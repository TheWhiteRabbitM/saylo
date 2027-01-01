package io.paritytech.polkadotapp.lightclient

import com.neovisionaries.ws.client.WebSocket
import com.neovisionaries.ws.client.WebSocketAdapter
import com.neovisionaries.ws.client.WebSocketException
import io.mockk.coEvery
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertThrows
import org.junit.Test
import uniffi.truapi_provider.ChainCloseReason
import uniffi.truapi_provider.ChainMessageListener
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException

class ProviderWebSocketTest {
    private val connection: OpenChain = mockk(relaxed = true)
    private val opened = CompletableFuture<Unit>()
    private val failed = CompletableFuture<Throwable>()
    private val received = CompletableFuture<String>()

    @Test
    fun `carries requests and answers`() {
        lateinit var provider: ChainMessageListener
        val socket = socket { provider = it; connection }

        opened.get(5, TimeUnit.SECONDS)
        socket.sendText("question")
        provider.onMessage("answer")

        verify { connection.send("question") }
        assertEquals("answer", received.get(5, TimeUnit.SECONDS))
    }

    @Test
    fun `a library that cannot start is reported as a failed connection`() {
        socket { throw UnsatisfiedLinkError() }

        assertNotNull(failed.get(5, TimeUnit.SECONDS))
    }

    @Test
    fun `the connection is released once`() {
        lateinit var provider: ChainMessageListener
        val socket = socket { provider = it; connection }
        opened.get(5, TimeUnit.SECONDS)

        socket.disconnect()
        provider.onClosed(ChainCloseReason.StreamEnded)

        verify(exactly = 1) { connection.close() }
    }

    @Test
    fun `the connection opens only once the chain can be used`() {
        val usable = CompletableDeferred<Unit>()
        coEvery { connection.awaitUsable() } coAnswers { usable.await() }
        socket { connection }

        assertThrows(TimeoutException::class.java) { opened.get(300, TimeUnit.MILLISECONDS) }
        usable.complete(Unit)

        opened.get(5, TimeUnit.SECONDS)
    }

    private fun socket(open: (ChainMessageListener) -> OpenChain): WebSocket =
        ProviderWebSocketFactory(open).createSocket("wss://ignored").apply {
            addListener(object : WebSocketAdapter() {
                override fun onConnected(websocket: WebSocket, headers: Map<String, List<String>>) {
                    opened.complete(Unit)
                }

                override fun onConnectError(websocket: WebSocket, exception: WebSocketException) {
                    failed.complete(exception)
                }

                override fun onTextMessage(websocket: WebSocket, text: String) {
                    received.complete(text)
                }
            })
            connectAsynchronously()
        }
}
