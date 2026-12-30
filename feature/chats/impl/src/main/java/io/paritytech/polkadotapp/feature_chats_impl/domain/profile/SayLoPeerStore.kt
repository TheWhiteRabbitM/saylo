package io.paritytech.polkadotapp.feature_chats_impl.domain.profile

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import io.paritytech.polkadotapp.common.domain.model.AccountId
import io.paritytech.polkadotapp.common.domain.privacy.SayLoPrivacy
import io.paritytech.polkadotapp.feature_chats_impl.domain.groups.SayLoGroupStore
import io.paritytech.polkadotapp.feature_chats_impl.domain.groups.hex
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Which contacts have been seen using SayLo, and which already know that we do. A contact that never sent
 * anything only SayLo writes is unknown: that is not proof of another app. Keys are account ids in hex.
 */
@Singleton
class SayLoPeerStore @Inject constructor(
    @ApplicationContext context: Context,
    private val privacy: SayLoPrivacy,
    private val nicknameStore: SayLoNicknameStore,
    private val groupStore: SayLoGroupStore,
) {
    private val prefs = context.getSharedPreferences("saylo_peers", Context.MODE_PRIVATE)
    private val seen = MutableStateFlow(readSet(KEY_SEEN))

    fun observe(): Flow<Set<String>> = combine(
        seen,
        nicknameStore.observeContactNicknames(),
        groupStore.observe(),
    ) { seen, nicknames, groups -> seen + nicknames.keys + groups.values.flatMap { it.ready } }
        .distinctUntilChanged()

    /** The mark our next message to [contact] has to carry, or null when there is nothing to tell. */
    suspend fun pendingMark(contact: AccountId): String? {
        val key = contact.hex()
        if (!privacy.settings.value.announceSayLo || key in readSet(KEY_ANNOUNCED)) return null
        return if (key in observe().first()) MARK_ANSWER else MARK_HELLO
    }

    @Synchronized
    fun markAnnounced(contact: AccountId) = writeSet(KEY_ANNOUNCED, readSet(KEY_ANNOUNCED) + contact.hex())

    /** [mark] is null when the message was SayLo's own in some other way, such as a timer or a group. */
    @Synchronized
    fun onSeen(contact: AccountId, mark: String?) {
        val key = contact.hex()
        seen.update { it + key }
        writeSet(KEY_SEEN, seen.value)

        // They say hello because they don't know about us, for instance after a reinstall.
        if (mark == MARK_HELLO) writeSet(KEY_ANNOUNCED, readSet(KEY_ANNOUNCED) - key)
    }

    private fun readSet(key: String): Set<String> = prefs.getStringSet(key, emptySet())!!.toSet()

    private fun writeSet(key: String, values: Set<String>) = prefs.edit().putStringSet(key, values).apply()

    companion object {
        /** From somebody who does not know that we use SayLo. */
        const val MARK_HELLO = "1"
        private const val MARK_ANSWER = "2"
        private const val KEY_SEEN = "seen"
        private const val KEY_ANNOUNCED = "announced"
    }
}
