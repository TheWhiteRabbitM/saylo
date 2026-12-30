package io.paritytech.polkadotapp.feature_chats_impl.domain.profile

/** The name of a document, which the shared message format has no place for. It is only shown, never used as a path. */
object SayLoFileName {
    private const val MAX_BYTES = 90
    private const val MAX_SHOWN = 90
    private const val MAX_EXTENSION = 10

    fun forSending(name: String): String? {
        val clean = clean(name) ?: return null
        if (clean.encodeToByteArray().size <= MAX_BYTES) return clean

        val extension = clean.substringAfterLast('.', "").takeIf { it.length in 1..MAX_EXTENSION }?.let { ".$it" }.orEmpty()
        var base = clean.removeSuffix(extension)
        while (base.isNotEmpty() && (base + ELLIPSIS + extension).encodeToByteArray().size > MAX_BYTES) base = base.dropLast(1)
        if (base.lastOrNull()?.isHighSurrogate() == true) base = base.dropLast(1)

        return base + ELLIPSIS + extension
    }

    fun ofMessage(text: String?): String? = text?.let(SayLoMessageMeta::extract)?.get(SayLoMessageMeta.FILE_NAME)?.let(::clean)?.take(MAX_SHOWN)

    // Without the characters that change the writing direction, a name cannot disguise its extension.
    private fun clean(name: String): String? = name
        .filterNot { it.isISOControl() || it.category == CharCategory.FORMAT || it == '/' || it == '\\' }
        .trim()
        .ifEmpty { null }

    private const val ELLIPSIS = "…"
}
