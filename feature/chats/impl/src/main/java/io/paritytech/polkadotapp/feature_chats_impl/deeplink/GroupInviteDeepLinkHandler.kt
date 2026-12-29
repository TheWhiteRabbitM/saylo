package io.paritytech.polkadotapp.feature_chats_impl.deeplink

import android.net.Uri
import io.paritytech.polkadotapp.common.data.memory.ComputationalScope
import io.paritytech.polkadotapp.common.presentation.deeplink.DeepLinkHandler
import io.paritytech.polkadotapp.common.presentation.deeplink.DeeplinkProcessingOutcome
import io.paritytech.polkadotapp.common.utils.requireNotNull
import io.paritytech.polkadotapp.common.utils.runCancellableCatching
import io.paritytech.polkadotapp.feature_account_api.data.repository.AccountRepository
import io.paritytech.polkadotapp.feature_account_api.data.repository.awaitAccountsInitialized
import io.paritytech.polkadotapp.feature_chats_impl.domain.groups.invite.SayLoGroupLink
import io.paritytech.polkadotapp.feature_chats_impl.domain.groups.invite.SayLoJoinInbox
import javax.inject.Inject

/** Group invite links, tapped or scanned. The scheme is SayLo's own, so other apps never catch them. */
internal class GroupInviteDeepLinkHandler @Inject constructor(
    private val accountRepository: AccountRepository,
    private val inbox: SayLoJoinInbox,
) : DeepLinkHandler {
    override suspend fun canHandle(data: Uri) = SayLoGroupLink.parse(data.toString()) != null

    context(scope: ComputationalScope)
    override suspend fun handle(data: Uri): Result<DeeplinkProcessingOutcome> = runCancellableCatching { SayLoGroupLink.parse(data.toString()) }
        .requireNotNull { IllegalArgumentException("Not a group invite") }
        .map { link ->
            accountRepository.awaitAccountsInitialized()

            DeeplinkProcessingOutcome.Navigate { inbox.open(link) }
        }
}
