package io.paritytech.polkadotapp.feature_chats_impl.domain.shareToChat

import android.net.Uri
import io.paritytech.polkadotapp.feature_chats_impl.domain.models.ShareSessionId
import javax.inject.Inject
import javax.inject.Singleton

class ForwardedMessage(
    val text: String?,
    val uri: Uri?,
    val mimeType: String?,
    val fileName: String?,
    val sessionId: ShareSessionId = ShareSessionId.new(),
)

/**
 * The message being forwarded, kept in memory only. The share screen takes files of SayLo itself from here and never
 * from its arguments, which another app could have written.
 */
@Singleton
class ForwardedMessages @Inject constructor() {
    @Volatile
    private var current: ForwardedMessage? = null

    fun put(message: ForwardedMessage) {
        current = message
    }

    fun get(sessionId: ShareSessionId): ForwardedMessage? = current?.takeIf { it.sessionId == sessionId }

    fun remove(sessionId: ShareSessionId) {
        if (get(sessionId) != null) current = null
    }
}
