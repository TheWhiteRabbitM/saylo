package io.paritytech.polkadotapp.common.data.network

import com.google.gson.Gson
import com.neovisionaries.ws.client.WebSocketFactory
import io.novasama.substrate_sdk_android.wsrpc.SocketService
import io.novasama.substrate_sdk_android.wsrpc.recovery.Reconnector
import io.novasama.substrate_sdk_android.wsrpc.request.RequestExecutor
import javax.inject.Inject

class SocketServiceFactory @Inject constructor(
    private val jsonMapper: Gson,
) {
    fun create(webSocketFactory: WebSocketFactory) = SocketService(
        jsonMapper = jsonMapper,
        logger = WsConnectionLogger(ignoreStateMachineLogs = true),
        webSocketFactory = webSocketFactory,
        reconnector = Reconnector(),
        requestExecutor = RequestExecutor()
    )
}
