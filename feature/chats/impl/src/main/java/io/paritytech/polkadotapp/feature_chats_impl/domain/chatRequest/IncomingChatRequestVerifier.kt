package io.paritytech.polkadotapp.feature_chats_impl.domain.chatRequest

import io.paritytech.polkadotapp.common.domain.model.X25519PublicKey
import io.paritytech.polkadotapp.common.utils.flatMap
import io.paritytech.polkadotapp.feature_chats_api.domain.model.ChatRequestId
import io.paritytech.polkadotapp.feature_chats_api.domain.model.Contact
import io.paritytech.polkadotapp.feature_chats_api.domain.model.IdentityProof
import io.paritytech.polkadotapp.feature_chats_impl.data.chatRequest.model.toDomain
import io.paritytech.polkadotapp.feature_chats_impl.data.chatRequest.signerAccountId
import io.paritytech.polkadotapp.feature_chats_impl.domain.usecase.GetChatPeerContactDataUseCase
import io.paritytech.polkadotapp.feature_chats_impl.domain.usecase.requirePeer
import io.paritytech.polkadotapp.feature_chats_transport_protocol.scale.VersionedRequestContent
import javax.inject.Inject

interface IncomingChatRequestVerifier {
    suspend fun verify(request: IncomingChatRequestStatement.Request): Result<Unit>

    /**
     * Succeeds only when [contact] made [request]. Relies on the chat key saved with the contact: the one
     * a node reports now could belong to whoever runs that node.
     */
    suspend fun verifyFrom(request: IncomingChatRequestStatement.Request, contact: Contact): Result<Unit>

    suspend fun verifyCancel(cancel: IncomingChatRequestStatement.Cancel): Result<Unit>
}

class RealIncomingChatRequestVerifier @Inject constructor(
    private val identityProofCodec: IdentityProofCodec,
    private val getChatPeerContactDataUseCase: GetChatPeerContactDataUseCase,
) : IncomingChatRequestVerifier {
    override suspend fun verify(request: IncomingChatRequestStatement.Request): Result<Unit> {
        return when (val content = request.content) {
            is VersionedRequestContent.V1 -> Result.success(Unit)

            is VersionedRequestContent.V2 -> {
                val proof = content.content.identityProof.toDomain()
                peerChatPubKeyOf(proof)
                    .flatMap { peerKey -> identityProofCodec.verify(proof, request.proof.signerAccountId(), peerKey) }
                    .flatMap { verified -> requireVerified(verified, request.requestId) }
            }
        }
    }

    override suspend fun verifyFrom(request: IncomingChatRequestStatement.Request, contact: Contact): Result<Unit> {
        if (request.peerIdentityAccountId() != contact.accountId) {
            return Result.failure(IllegalStateException("Chat request ${request.requestId} comes from another account"))
        }

        return when (val content = request.content) {
            // The transport has checked this signature, and the signer is the identity compared above.
            is VersionedRequestContent.V1 -> Result.success(Unit)

            is VersionedRequestContent.V2 -> {
                val proof = content.content.identityProof.toDomain()
                identityProofCodec.verify(proof, request.proof.signerAccountId(), contact.chatKey)
                    .flatMap { verified -> requireVerified(verified, request.requestId) }
            }
        }
    }

    override suspend fun verifyCancel(cancel: IncomingChatRequestStatement.Cancel): Result<Unit> {
        return peerChatPubKeyOf(cancel.identityProof)
            .flatMap { peerKey -> identityProofCodec.verifyCancel(cancel.identityProof, cancel.requestId, peerKey) }
            .flatMap { verified -> requireVerified(verified, cancel.requestId) }
    }

    private fun requireVerified(verified: Boolean, requestId: ChatRequestId): Result<Unit> {
        return if (verified) Result.success(Unit) else Result.failure(IllegalStateException("IdentityProof verification failed for chat request $requestId"))
    }

    private suspend fun peerChatPubKeyOf(proof: IdentityProof): Result<X25519PublicKey> {
        return getChatPeerContactDataUseCase.requirePeer(proof.identityAccountId)
            .map { peer -> peer.chatKey }
    }
}
