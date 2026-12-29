package io.paritytech.polkadotapp.feature_chats_impl.domain.groups.invite

import java.util.Base64

/**
 * What an invite link says: whom to ask, and a random [token] only the owner can match to a group. Neither the members
 * nor the group id are in it. It all travels in the URL fragment, which the browser never sends to the page's server.
 */
data class SayLoGroupLink(
    val owner: String,
    val token: String,
    val groupName: String,
) {
    fun toWebUrl(): String = WEB_BASE + toPayload()

    fun toAppUrl(): String = APP_BASE + toPayload()

    private fun toPayload(): String {
        val name = Base64.getUrlEncoder().withoutPadding().encodeToString(groupName.encodeToByteArray())
        return "${owner.removePrefix("0x")}.$token.$name"
    }

    companion object {
        private const val WEB_BASE = "https://thewhiterabbitm.github.io/saylo/join/#"
        private const val APP_BASE = "saylo://join/#"
        private const val MAX_NAME_LENGTH = 64

        private val LINK_REGEX = Regex(
            """^(?:https://thewhiterabbitm\.github\.io/saylo/join/?|saylo://join/?)#([0-9a-f]{64})\.([0-9a-f]{32})\.([A-Za-z0-9_-]{1,400})$"""
        )

        fun parse(text: String): SayLoGroupLink? {
            val (owner, token, encodedName) = LINK_REGEX.find(text.trim())?.destructured ?: return null
            val name = runCatching { Base64.getUrlDecoder().decode(encodedName).decodeToString() }.getOrNull()
                ?.filterNot { it.isISOControl() }
                ?.trim()
                ?.take(MAX_NAME_LENGTH)
            return if (name.isNullOrEmpty()) null else SayLoGroupLink(owner = "0x$owner", token = token, groupName = name)
        }
    }
}
