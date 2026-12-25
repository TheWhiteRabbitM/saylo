package io.paritytech.polkadotapp.feature_chats_impl.domain.profile

/**
 * Web link to a photo kept on the Bulletin chain, for contacts whose app cannot download it. The ticket
 * and the hash travel in the URL fragment, which the browser never sends to the page's server.
 */
object SayLoPhotoLink {
    private const val BASE = "https://thewhiterabbitm.github.io/bulletin-view/#"

    fun of(ticket: ByteArray, identifier: ByteArray): String = BASE + ticket.hex() + "." + identifier.hex()

    /**
     * Appends [link] to a caption, keeping any [SayLoMessageMeta] block at the end. Disappearing and
     * view-once photos get no link: it would still open after the message is gone.
     */
    fun addTo(caption: String?, link: String): String? {
        val meta = caption?.let(SayLoMessageMeta::extract).orEmpty()
        val ephemeral = SayLoMessageMeta.VIEW_ONCE in meta ||
            (meta[SayLoMessageMeta.EXPIRES_IN_SECONDS]?.toIntOrNull() ?: 0) > 0
        if (ephemeral) return caption

        val visible = caption?.let(SayLoMessageMeta::strip).orEmpty()
        val withLink = listOf(visible, link).filter { it.isNotEmpty() }.joinToString("\n")
        return if (meta.isEmpty()) withLink else withLink + SayLoMessageMeta.encode(meta)
    }

    /** Hides the link from clients that already show the photo itself. */
    fun strip(text: String): String = text.lineSequence().filterNot { it.startsWith(BASE) }.joinToString("\n")

    private fun ByteArray.hex() = joinToString("") { "%02x".format(it) }
}
