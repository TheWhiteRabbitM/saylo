package io.paritytech.polkadotapp.feature_calls_impl.domain.call

import io.paritytech.polkadotapp.common.R as RCommon
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.Flow
import dagger.hilt.android.qualifiers.ApplicationContext
import android.content.Context
import io.paritytech.polkadotapp.feature_chats_api.domain.model.privacyKey
import io.paritytech.polkadotapp.common.domain.privacy.SayLoSessionMode
import io.paritytech.polkadotapp.common.domain.privacy.SayLoPrivacy
import io.paritytech.polkadotapp.feature_chats_api.domain.ContactDisplayProvider
import io.paritytech.polkadotapp.feature_chats_api.domain.model.ChatId
import io.paritytech.polkadotapp.feature_chats_api.domain.model.ContactAvatar
import io.paritytech.polkadotapp.feature_chats_api.domain.model.contactOrNull
import io.paritytech.polkadotapp.feature_chats_api.domain.username.FallbackUsernameGenerator
import javax.inject.Inject

data class CallerDisplay(
    val name: String,
    val avatar: ContactAvatar?,
)

class CallInteractor @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val privacy: SayLoPrivacy,
    private val contactDisplayProvider: ContactDisplayProvider,
    private val fallbackUsernameGenerator: FallbackUsernameGenerator,
) {
    /** The call screen can be open above the lock, so a hidden contact has a name there only while hidden chats are shown. */
    fun observeCallerDisplay(chatId: ChatId): Flow<CallerDisplay> = combine(privacy.mode, privacy.hiddenChats) { mode, hidden ->
        val isMasked = mode == SayLoSessionMode.DECOY || (chatId.privacyKey() in hidden && mode != SayLoSessionMode.REVEALED)
        if (isMasked) CallerDisplay(context.getString(RCommon.string.app_brand_name), avatar = null) else getCallerDisplay(chatId)
    }

    private suspend fun getCallerDisplay(chatId: ChatId): CallerDisplay {
        val accountId = chatId.contactOrNull()?.contactAccountId ?: return CallerDisplay("", null)
        val display = contactDisplayProvider.getContactDisplay(accountId)
        return CallerDisplay(
            name = display?.username ?: fallbackUsernameGenerator.generateFromAccountId(accountId),
            avatar = display?.avatar,
        )
    }
}
