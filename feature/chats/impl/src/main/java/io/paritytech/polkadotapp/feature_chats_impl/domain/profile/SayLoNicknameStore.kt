package io.paritytech.polkadotapp.feature_chats_impl.domain.profile

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import io.paritytech.polkadotapp.common.domain.model.AccountId
import io.paritytech.polkadotapp.feature_chats_api.domain.profile.SAYLO_NICKNAME_MAX_LENGTH
import io.paritytech.polkadotapp.feature_chats_api.domain.profile.SayLoProfileRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import org.json.JSONObject
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Our own visible name, which contacts already received its current revision, and the names
 * contacts announced to us. Keys are lowercase 0x-prefixed account ids.
 */
@Singleton
class SayLoNicknameStore @Inject constructor(
    @ApplicationContext context: Context,
) : SayLoProfileRepository {
    private val prefs = context.getSharedPreferences("saylo_profile", Context.MODE_PRIVATE)

    private val myNickname = MutableStateFlow(prefs.getString(KEY_MY_NAME, null))
    private val contactNicknames = MutableStateFlow(readMap(KEY_CONTACT_NAMES))

    override fun observeMyNickname(): Flow<String?> = myNickname.asStateFlow()

    override suspend fun setMyNickname(nickname: String?) {
        val cleaned = nickname?.trim()?.take(SAYLO_NICKNAME_MAX_LENGTH)?.takeIf { it.isNotEmpty() }
        if (cleaned == myNickname.value) return
        synchronized(this) {
            myNickname.value = cleaned
            val revision = prefs.getInt(KEY_REVISION, 0) + 1
            prefs.edit()
                .putString(KEY_MY_NAME, cleaned)
                .putInt(KEY_REVISION, revision)
                .apply()
        }
    }

    fun observeContactNicknames(): StateFlow<Map<String, String>> = contactNicknames.asStateFlow()

    fun nicknameOf(accountId: AccountId): String? = contactNicknames.value[accountId.key()]

    /** Our name to send to this contact ("" when cleared), or null when they already have the current one. */
    fun pendingNickname(contact: AccountId): String? {
        val revision = prefs.getInt(KEY_REVISION, 0)
        if (revision == 0) return null
        val announced = readMap(KEY_ANNOUNCED)[contact.key()]?.toIntOrNull() ?: 0
        if (announced >= revision) return null
        return myNickname.value.orEmpty()
    }

    @Synchronized
    fun markAnnounced(contact: AccountId) {
        val announced = readMap(KEY_ANNOUNCED) + (contact.key() to prefs.getInt(KEY_REVISION, 0).toString())
        prefs.edit().putString(KEY_ANNOUNCED, JSONObject(announced).toString()).apply()
    }

    @Synchronized
    fun onNicknameReceived(contact: AccountId, nickname: String) {
        // A peer must not be able to fake the verified badge or the "nickname · on-chain name" separator.
        val cleaned = nickname.filterNot { it in SPOOF_CHARACTERS }.replace(Regex("\\s+"), " ").trim().take(SAYLO_NICKNAME_MAX_LENGTH)
        contactNicknames.update { current ->
            if (cleaned.isEmpty()) current - contact.key() else current + (contact.key() to cleaned)
        }
        prefs.edit().putString(KEY_CONTACT_NAMES, JSONObject(contactNicknames.value).toString()).apply()
    }

    fun observeNicknameOf(accountId: AccountId): Flow<String?> = contactNicknames.map { it[accountId.key()] }

    private fun readMap(key: String): Map<String, String> = runCatching {
        val json = JSONObject(prefs.getString(key, "{}")!!)
        json.keys().asSequence().associateWith { json.getString(it) }
    }.getOrDefault(emptyMap())

    private fun AccountId.key(): String = toString().lowercase()

    private companion object {
        const val KEY_MY_NAME = "my_name"
        const val KEY_REVISION = "my_name_revision"
        const val KEY_ANNOUNCED = "announced"
        const val KEY_CONTACT_NAMES = "contact_names"
    }
}

private val SPOOF_CHARACTERS = setOf('✓', '✔', '☑', '·', '•', '∙', '⋅', '\u200E', '\u200F', '\u202A', '\u202B', '\u202C', '\u202D', '\u202E', '\u2066', '\u2067', '\u2068', '\u2069')
