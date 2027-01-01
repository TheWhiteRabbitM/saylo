package io.paritytech.polkadotapp.feature_statement_store_impl.data

import com.google.gson.Gson
import io.novasama.substrate_sdk_android.extensions.fromHex
import io.novasama.substrate_sdk_android.extensions.toHexString
import io.novasama.substrate_sdk_android.koltinx_serialization_scale.binary.BinaryScale
import io.novasama.substrate_sdk_android.wsrpc.executeAsync
import io.novasama.substrate_sdk_android.wsrpc.request.DeliveryType
import io.novasama.substrate_sdk_android.wsrpc.subscription.response.SubscriptionChange
import io.novasama.substrate_sdk_android.wsrpc.subscriptionFlow
import io.paritytech.polkadotapp.chains.multiNetwork.ChainRegistry
import io.paritytech.polkadotapp.chains.multiNetwork.KnownChains
import io.paritytech.polkadotapp.chains.multiNetwork.connection.ChainConnection
import io.paritytech.polkadotapp.common.utils.flatMap
import io.paritytech.polkadotapp.common.utils.runCancellableCatching
import io.paritytech.polkadotapp.feature_statement_store_api.data.Statement
import io.paritytech.polkadotapp.feature_statement_store_api.data.StatementStoreService
import io.paritytech.polkadotapp.feature_statement_store_api.data.StatementSubmitError
import io.paritytech.polkadotapp.feature_statement_store_api.data.StatementsPage
import io.paritytech.polkadotapp.feature_statement_store_api.data.TopicFilter
import io.paritytech.polkadotapp.feature_statement_store_impl.data.models.requests.SubmitStatementRequest
import io.paritytech.polkadotapp.feature_statement_store_impl.data.models.requests.SubscribeStatementRequest
import io.paritytech.polkadotapp.feature_statement_store_impl.data.models.response.RejectionReason
import io.paritytech.polkadotapp.feature_statement_store_impl.data.models.response.StatementSubscriptionResponse
import io.paritytech.polkadotapp.feature_statement_store_impl.data.models.response.SubmitStatementOutcome
import io.paritytech.polkadotapp.feature_statement_store_impl.data.models.response.SubmitStatementResult
import io.paritytech.polkadotapp.feature_statement_store_impl.data.models.response.determineOutcome
import io.paritytech.polkadotapp.feature_statement_store_impl.data.models.scale.toDomain
import io.paritytech.polkadotapp.feature_statement_store_impl.data.models.scale.toRemote
import io.paritytech.polkadotapp.common.utils.KeepAwake
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.transformWhile
import kotlinx.serialization.decodeFromByteArray
import kotlinx.serialization.encodeToByteArray
import timber.log.Timber
import javax.inject.Inject
import kotlin.time.Duration.Companion.seconds
import io.paritytech.polkadotapp.feature_statement_store_impl.data.models.scale.StatementRemote as ScaleStatement

private val RETRY_DELAY = 2.seconds
private const val MAX_RETRIES = 10

class RealStatementStoreService @Inject constructor(
    private val chainRegistry: ChainRegistry,
    private val knownChains: KnownChains,
    private val gson: Gson,
    private val keepAwake: KeepAwake,
) : StatementStoreService {
    override suspend fun submitStatement(statement: Statement): Result<Unit> = runCatching {
        val request = statement.toRequest()

        var lastResult: SubmitStatementResult? = null

        repeat(MAX_RETRIES) { attempt ->
            val submitResult = attemptSubmit(request, getConnection())

            when (submitResult.determineOutcome()) {
                SubmitStatementOutcome.ACCEPTED -> return@runCatching
                SubmitStatementOutcome.RETRIABLE_FAILURE -> {
                    lastResult = submitResult

                    Timber.e("Attempt ${attempt + 1} of $MAX_RETRIES failed: $submitResult. Retrying in $RETRY_DELAY...")

                    delay(RETRY_DELAY)
                }
                SubmitStatementOutcome.FATAL_FAILURE -> {
                    error("Fatal statement store submission error: $submitResult")
                }
            }
        }

        error("Statement submit failed after $MAX_RETRIES attempts! Last result: $lastResult")
    }

    override suspend fun submitStatementOnce(statement: Statement): Result<Unit> {
        return runCancellableCatching { attemptSubmit(statement.toRequest(), getServerConnection()) }
            .flatMap { submitResult -> submitResult.toSingleAttemptResult() }
    }

    private fun SubmitStatementResult.toSingleAttemptResult(): Result<Unit> {
        if (determineOutcome() == SubmitStatementOutcome.ACCEPTED) return Result.success(Unit)

        val error = when ((this as? SubmitStatementResult.Rejected)?.reason) {
            RejectionReason.NoAllowance -> StatementSubmitError.NoAllowance()
            is RejectionReason.ChannelPriorityTooLow -> StatementSubmitError.ChannelPriorityTooLow()
            is RejectionReason.AccountFull, is RejectionReason.DataTooLarge -> StatementSubmitError.NoRoom()
            else -> StatementSubmitError.Rejected(toString())
        }
        return Result.failure(error)
    }

    private fun Statement.toRequest(): SubmitStatementRequest {
        val remote = toRemote()
        val encoded = BinaryScale.encodeToByteArray(remote).toHexString(withPrefix = true)
        return SubmitStatementRequest(encoded)
    }

    private suspend fun attemptSubmit(request: SubmitStatementRequest, connection: ChainConnection): SubmitStatementResult {
        val response = connection.socketService.executeAsync(
            request = request,
            deliveryType = DeliveryType.AT_MOST_ONCE
        )
        if (connection.isDirect && response.error != null) return SubmitStatementResult.Unconfirmed

        return SubmitStatementResult.parse(gson, response.result)
    }

    override suspend fun fetchStatements(filter: TopicFilter): Result<List<Statement>> = runCatching {
        val allStatements = mutableListOf<Statement>()
        var failure: Throwable? = null

        statementPages(filter, getServerConnection())
            .transformWhile { page ->
                emit(page)
                page.fold(onSuccess = { !it.isComplete }, onFailure = { false })
            }
            .collect { page ->
                page.onSuccess { allStatements.addAll(it.statements) }.onFailure { failure = it }
            }

        failure?.let { throw it }
        allStatements
    }

    override fun subscribeStatements(filter: TopicFilter): Flow<Result<StatementsPage>> = flow {
        emitAll(statementPages(filter, getConnection()).onEach { keepAwake.forAMoment() })
    }

    private fun statementPages(filter: TopicFilter, connection: ChainConnection): Flow<Result<StatementsPage>> {
        val pages = connection.socketService.subscriptionFlow(
            request = SubscribeStatementRequest(filter),
            unsubscribeMethod = "statement_unsubscribeStatement"
        ).map { change -> runCatching { parsePage(change) } }

        return if (connection.isDirect) pages.completedByReplay() else pages
    }

    private fun parsePage(change: SubscriptionChange): StatementsPage {
        val response = parseSubscriptionChange(change)
        return StatementsPage(
            statements = parseStatements(response.data.statements),
            isComplete = response.data.remaining == 0
        )
    }

    private fun parseSubscriptionChange(change: SubscriptionChange): StatementSubscriptionResponse {
        val tree = gson.toJsonTree(change.params.result)
        return gson.fromJson(tree, StatementSubscriptionResponse::class.java)
    }

    // Anyone can put a malformed statement under a public topic: it must not take the others down with it.
    private fun parseStatements(hexContents: List<String>): List<Statement> = hexContents.mapNotNull { hexContent ->
        runCatching { parseStatement(hexContent) }
            .onFailure { Timber.w(it, "Skipping a statement that cannot be read") }
            .getOrNull()
    }

    private fun parseStatement(hexContent: String): Statement {
        val remote = BinaryScale.decodeFromByteArray<ScaleStatement>(hexContent.fromHex())
        return remote.toDomain()
    }

    private suspend fun getConnection(): ChainConnection = chainRegistry.getConnection(knownChains.people)

    // A light client says that it passed a statement on even if every node then drops it, for example for lack of room,
    // and its peers do not send back what it sent them. Whoever acts on the answer needs the one of a node.
    private suspend fun getServerConnection(): ChainConnection = chainRegistry.getServerConnection(knownChains.people)
}
