package io.paritytech.polkadotapp.feature_chats_impl.domain.update

import org.json.JSONObject

data class SayLoUpdate(
    val versionCode: Long,
    val versionName: String,
    val notes: String,
) {
    /** Built here and not read from the network, so that a tampered file can't send anybody elsewhere. */
    val downloadUrl: String get() = "$RELEASES_URL$versionName"

    companion object {
        private const val RELEASES_URL = "https://github.com/TheWhiteRabbitM/saylo/releases/tag/v"
        private const val DEFAULT_LANGUAGE = "en"
        private const val MAX_NOTES_LENGTH = 300
        private val VERSION_NAME_REGEX = Regex("[0-9A-Za-z][0-9A-Za-z.-]{0,31}")

        fun parse(json: String, language: String): SayLoUpdate? = runCatching {
            val root = JSONObject(json)
            val name = root.getString("name")
            if (!VERSION_NAME_REGEX.matches(name)) return null

            val notes = root.optJSONObject("notes")
            SayLoUpdate(
                versionCode = root.getLong("code"),
                versionName = name,
                notes = notes?.optString(language).orEmpty().ifEmpty { notes?.optString(DEFAULT_LANGUAGE).orEmpty() }.take(MAX_NOTES_LENGTH),
            )
        }.getOrNull()
    }
}
