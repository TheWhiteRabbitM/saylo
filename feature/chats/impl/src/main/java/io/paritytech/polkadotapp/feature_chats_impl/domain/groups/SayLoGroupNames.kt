package io.paritytech.polkadotapp.feature_chats_impl.domain.groups

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import io.paritytech.polkadotapp.common.domain.model.AccountId
import io.paritytech.polkadotapp.feature_chats_api.domain.username.FallbackUsernameGenerator
import io.paritytech.polkadotapp.feature_chats_impl.data.repository.ContactsRepository
import io.paritytech.polkadotapp.feature_chats_impl.domain.profile.SayLoNicknameStore
import io.paritytech.polkadotapp.feature_usernames_api.domain.usecase.ResolveUsernamesUseCase
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Duration.Companion.seconds

/** Names of group members, including those who are not in our contacts. */
@Singleton
class SayLoGroupNames @Inject constructor(
    @ApplicationContext context: Context,
    private val nicknameStore: SayLoNicknameStore,
    private val contactsRepository: ContactsRepository,
    private val resolveUsernames: ResolveUsernamesUseCase,
    private val fallbackUsernameGenerator: FallbackUsernameGenerator,
) {
    private val prefs = context.getSharedPreferences("saylo_group_names", Context.MODE_PRIVATE)
    private val withoutUsername = ConcurrentHashMap.newKeySet<AccountId>()

    /** The name known so far, without waiting for the network. */
    fun cachedNameOf(member: AccountId): String {
        val username = prefs.getString(member.hex(), null) ?: fallbackUsernameGenerator.generateFromAccountId(member)
        val nickname = nicknameStore.nicknameOf(member)?.takeIf { it != username }

        // The on-chain name stays visible next to a self-chosen nickname so nobody can pose as another member.
        val name = if (nickname != null) "$nickname · $username" else username
        return name.replace('\n', ' ')
    }

    suspend fun nameOf(member: AccountId): String {
        val key = member.hex()
        val contactName = contactsRepository.getContact(member)?.username
        val username = contactName ?: if (prefs.contains(key)) null else lookUp(member)
        if (username != null && username != prefs.getString(key, null)) prefs.edit().putString(key, username).apply()

        return cachedNameOf(member)
    }

    private suspend fun lookUp(member: AccountId): String? {
        if (member in withoutUsername) return null
        val names = withTimeoutOrNull(LOOKUP_LIMIT) { resolveUsernames(listOf(member)) }?.getOrNull() ?: return null
        val username = names[member]?.getDisplayUsername()
        if (username == null) withoutUsername += member
        return username
    }

    private companion object {
        val LOOKUP_LIMIT = 5.seconds
    }
}
