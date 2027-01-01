package io.paritytech.polkadotapp.feature_sso_impl.data

import io.paritytech.polkadotapp.common.utils.flatRecover
import io.paritytech.polkadotapp.feature_account_api.domain.model.MetaAccount
import io.paritytech.polkadotapp.feature_statement_store_api.data.Statement
import io.paritytech.polkadotapp.feature_statement_store_api.data.StatementStoreService
import io.paritytech.polkadotapp.feature_statement_store_api.domain.StatementStoreMessageProver
import io.paritytech.polkadotapp.feature_statement_store_api.domain.models.StatementExpiry
import io.paritytech.polkadotapp.feature_statement_store_api.domain.prepareSignedStatement
import timber.log.Timber
import javax.inject.Inject
import kotlin.time.Duration.Companion.hours

// The device that scanned the code reads the answer within seconds, and it takes up room in our account until it expires.
private val ANSWER_LIFETIME = 1.hours

interface SsoHandshakeRepository {
    suspend fun submitHandshakeAnswer(
        body: Statement.Body,
        submitFrom: MetaAccount,
    ): Result<Unit>
}

class RealSsoHandshakeRepository @Inject constructor(
    private val statementStoreService: StatementStoreService,
    private val proverFactory: StatementStoreMessageProver.Factory,
) : SsoHandshakeRepository {
    override suspend fun submitHandshakeAnswer(
        body: Statement.Body,
        submitFrom: MetaAccount,
    ): Result<Unit> {
        val prover = proverFactory.createKeyPairProver(submitFrom)
        val shortLived = prover.prepareSignedStatement(body.expiringSoon())

        // A full account only takes a permanent answer, and so does a channel that already holds one.
        return statementStoreService.submitStatementOnce(shortLived).flatRecover { error ->
            Timber.i("ssoHandshake: no room for a short-lived answer (${error.message}); sending a permanent one")
            statementStoreService.submitStatement(prover.prepareSignedStatement(body))
        }
    }

    private fun Statement.Body.expiringSoon() = Statement.Body(
        channel = channel,
        expiry = StatementExpiry.createExpiringIn(ANSWER_LIFETIME),
        topic1 = topic1,
        data = data,
    )
}
