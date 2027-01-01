package io.paritytech.polkadotapp.lightclient

import com.neovisionaries.ws.client.DetachedWebSocket
import com.neovisionaries.ws.client.WebSocket
import com.neovisionaries.ws.client.WebSocketFactory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import timber.log.Timber
import uniffi.truapi_provider.ChainCloseReason
import uniffi.truapi_provider.ChainMessageListener
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/** A connection to a chain that runs inside the app. */
internal interface OpenChain {
    fun send(message: String)

    suspend fun awaitUsable()

    fun close()
}

/** Sockets that reach a chain through [open] and ignore the node address: the light client finds its own peers. */
internal class ProviderWebSocketFactory(
    private val open: (listener: ChainMessageListener) -> OpenChain,
) : WebSocketFactory() {
    override fun createSocket(uri: String): WebSocket = ProviderWebSocket(this, open)

    override fun createSocket(uri: String, timeout: Int): WebSocket = createSocket(uri)
}

// A failed start ends in CLOSED, so SocketService tries again as it does for any node.
private class ProviderWebSocket(
    factory: WebSocketFactory,
    private val open: (listener: ChainMessageListener) -> OpenChain,
) : DetachedWebSocket(factory), ChainMessageListener {
    private val lock = Any()
    private var connection: OpenChain? = null
    private var opening: Job? = null
    private var finished = false

    override fun connectAsynchronously(): WebSocket {
        reportConnecting()
        dialler.execute(::dial)
        return this
    }

    override fun sendText(message: String): WebSocket {
        synchronized(lock) { connection?.send(message) }
        return this
    }

    override fun disconnect(closeCode: Int, reason: String?, closeDelay: Long): WebSocket {
        finish()?.connection?.close()
        reportClosed()
        return this
    }

    override fun onMessage(message: String) {
        reportText(message)
    }

    override fun onClosed(reason: ChainCloseReason) {
        val finishing = finish() ?: return
        Timber.d("Light client connection closed: $reason")
        finishing.connection?.close()
        reportClosed()
    }

    private fun dial() {
        // Any failure must end in a closed socket, or the app would wait for this one forever.
        val opened = runCatching { open(this) }.getOrElse { error ->
            Timber.w(error, "Light client connection failed")
            synchronized(lock) { finished = true }
            reportConnectError(error)
            return
        }

        val adopted = synchronized(lock) {
            if (!finished) {
                connection = opened
                opening = scope.launch {
                    opened.awaitUsable()
                    reportOpen()
                }
            }
            !finished
        }
        if (!adopted) opened.close()
    }

    // Null when the socket had already finished, so a connection is released once.
    private fun finish(): Finishing? = synchronized(lock) {
        if (finished) return null
        finished = true
        opening?.cancel()
        Finishing(connection).also { connection = null }
    }

    private class Finishing(val connection: OpenChain?)

    private companion object {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

        val dialler: ExecutorService = Executors.newCachedThreadPool { task ->
            Thread(task, "light-client-dial").apply { isDaemon = true }
        }
    }
}
