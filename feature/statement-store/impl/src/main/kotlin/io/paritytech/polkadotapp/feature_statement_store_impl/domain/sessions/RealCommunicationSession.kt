package io.paritytech.polkadotapp.feature_statement_store_impl.domain.sessions

import io.paritytech.polkadotapp.common.data.encryption.MessageEncryption
import io.paritytech.polkadotapp.common.utils.InformationSize
import io.paritytech.polkadotapp.common.utils.exponentialRetryDelay
import io.paritytech.polkadotapp.common.utils.flatMap
import io.paritytech.polkadotapp.common.utils.logFailure
import io.paritytech.polkadotapp.common.utils.mapToSet
import io.paritytech.polkadotapp.common.utils.stateMachine.StateMachine
import io.paritytech.polkadotapp.feature_statement_store_api.domain.CommunicationSession
import io.paritytech.polkadotapp.feature_statement_store_api.domain.IsResponded
import io.paritytech.polkadotapp.feature_statement_store_api.domain.MessageCompactor
import io.paritytech.polkadotapp.feature_statement_store_api.domain.models.CommunicationSessionEvent
import io.paritytech.polkadotapp.feature_statement_store_api.domain.models.EncodedMessage
import io.paritytech.polkadotapp.feature_statement_store_api.domain.models.IncomingRequestAcknowledgement
import io.paritytech.polkadotapp.feature_statement_store_api.domain.models.IncomingRequestResponsePolicy
import io.paritytech.polkadotapp.feature_statement_store_api.domain.models.PendingMessageReplacementPolicy
import io.paritytech.polkadotapp.feature_statement_store_api.domain.models.StatementLifetime
import io.paritytech.polkadotapp.feature_statement_store_impl.domain.models.StatementTransportEvent
import io.paritytech.polkadotapp.feature_statement_store_impl.domain.models.defaultExpiry
import io.paritytech.polkadotapp.feature_statement_store_impl.domain.models.getRequest
import io.paritytech.polkadotapp.feature_statement_store_impl.domain.models.getRequests
import io.paritytech.polkadotapp.feature_statement_store_impl.domain.models.hasRequest
import io.paritytech.polkadotapp.feature_statement_store_impl.domain.sessions.stateMachine.CommunicationSideEffect
import io.paritytech.polkadotapp.feature_statement_store_impl.domain.sessions.stateMachine.CommunicationStateEvent
import io.paritytech.polkadotapp.feature_statement_store_impl.domain.sessions.stateMachine.states.Initialization
import io.paritytech.polkadotapp.feature_statement_store_impl.domain.sessions.stateMachine.states.PendingMessages
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicInteger
import kotlin.time.Duration.Companion.seconds

private val RESTART_DELAY = exponentialRetryDelay(initialDelay = 1.seconds, maxDelay = 60.seconds)

class RealCommunicationSession(
    private val topics: SessionTopics,
    private val communicationTransport: CommunicationTransport,
    private val encryption: MessageEncryption,
    private val maxStatementSize: InformationSize,
    private val compactor: MessageCompactor?,
    private val responsePolicy: IncomingRequestResponsePolicy,
    private val replacementPolicy: PendingMessageReplacementPolicy,
    private val statementLifetime: StatementLifetime,
    private val acknowledgement: IncomingRequestAcknowledgement,
    scope: CoroutineScope
) : CommunicationSession, CoroutineScope by scope {
    override val incomingSessionId = topics.incoming

    private val stateMachine = StateMachine(
        initialState = Initialization(PendingMessages(emptyList(), replacementPolicy), maxStatementSize, canCompact = compactor != null, statementLifetime),
        coroutineScope = this
    )

    private var incomingEventsPollingJob: Job? = null

    private val failuresInARow = AtomicInteger(0)

    // Kept apart from the submission failures, which every successful submission clears.
    private val handlingFailuresInARow = AtomicInteger(0)

    private val requestsToHandle = Channel<CommunicationSideEffect.SubmitResponse>(Channel.UNLIMITED)

    private val eventsFlow = MutableSharedFlow<CommunicationSessionEvent>()

    init {
        listenSideEffects()
        if (acknowledgement == IncomingRequestAcknowledgement.AFTER_HANDLING) handleRequestsInOrder()
    }

    private fun listenSideEffects() = launch {
        for (effect in stateMachine.sideEffects) {
            when (effect) {
                is CommunicationSideEffect.FetchInitialData -> {
                    fetchInitialData()
                }

                is CommunicationSideEffect.SubmitRequest -> {
                    submitRequest(effect.request)
                }

                is CommunicationSideEffect.SubmitResponse -> {
                    when (acknowledgement) {
                        IncomingRequestAcknowledgement.ON_RECEIPT -> respond(effect)
                        IncomingRequestAcknowledgement.AFTER_HANDLING -> requestsToHandle.send(effect)
                    }
                }

                is CommunicationSideEffect.StartPolling -> {
                    startPollingIncomingEvents()
                }

                is CommunicationSideEffect.StopPolling -> {
                    stopPollingIncomingEvents()
                }

                is CommunicationSideEffect.RequestReceived -> {
                    if (acknowledgement == IncomingRequestAcknowledgement.ON_RECEIPT) handleIncomingRequest(effect.request)
                }

                is CommunicationSideEffect.ResponseReceived -> {
                    handleIncomingResponse(effect.respondedMessages)
                }

                is CommunicationSideEffect.Compact -> {
                    compactMessages(effect.messages)
                }

                is CommunicationSideEffect.MessagesCompacted -> {
                    handleMessagesCompacted(effect.commit, effect.originals)
                }

                is CommunicationSideEffect.MessagesFoundOnServer -> {
                    handleMessagesFoundOnServer(effect.messages)
                }

                is CommunicationSideEffect.NotifyMessageTooLarge -> {
                    handleTooLargeMessage(effect.message, effect.maxAllowedSize)
                }
            }
        }
    }

    private fun fetchInitialData(): Job = launch {
        val failures = maxOf(failuresInARow.get(), handlingFailuresInARow.get())
        if (failures > 0) delay(RESTART_DELAY.delayFor(failures))

        val outgoingEventsDeferred = async { communicationTransport.fetchOutgoing() }
        val incomingEventsDeferred = async { communicationTransport.fetchIncoming() }

        val outgoingEventsResult = outgoingEventsDeferred.await()
        val incomingEventsResult = incomingEventsDeferred.await()

        val combinedResult = outgoingEventsResult.flatMap { outgoingEvents ->
            incomingEventsResult.map { incomingEvents ->
                outgoingEvents to incomingEvents
            }
        }

        combinedResult
            .onSuccess { (rawOutgoingEvents, rawIncomingEvents) ->
                val outgoingEvents = rawOutgoingEvents.sortedByDescending { it.expiry }
                val incomingEvents = rawIncomingEvents.sortedByDescending { it.expiry }

                if (outgoingEvents.hasRequest().not()) {
                    eventsFlow.emit(CommunicationSessionEvent.SentMessagesNotFound)
                }

                val lastUsedExpiry = outgoingEvents.defaultExpiry(statementLifetime)
                val outgoingPendingRequest = restoreOutgoingPendingRequest(outgoingEvents, incomingEvents)
                val incomingRequests = restoreIncomingRequests(outgoingEvents, incomingEvents)

                stateMachine.onEvent(
                    CommunicationStateEvent.InitialDataFetched(
                        outgoingPendingRequest = outgoingPendingRequest,
                        incomingRequests = incomingRequests,
                        lastUsedExpiry = lastUsedExpiry
                    )
                )
            }
            .onFailure {
                failuresInARow.incrementAndGet()
                eventsFlow.emit(CommunicationSessionEvent.SessionFailed(it))
                fetchInitialData()
            }
    }

    private fun restoreOutgoingPendingRequest(
        outgoingEvents: List<StatementTransportEvent>,
        incomingEvents: List<StatementTransportEvent>
    ): StatementTransportEvent.Request? {
        var outgoingPendingRequest: StatementTransportEvent.Request? = null

        val lastOutgoingRequest = outgoingEvents.getRequest()

        if (lastOutgoingRequest != null) {
            val incomingResponse = incomingEvents
                .find { it.requestId == lastOutgoingRequest.requestId && it is StatementTransportEvent.Response }

            if (incomingResponse == null) {
                outgoingPendingRequest = lastOutgoingRequest
            }
        }

        return outgoingPendingRequest
    }

    private fun restoreIncomingRequests(
        outgoingEvents: List<StatementTransportEvent>,
        incomingEvents: List<StatementTransportEvent>
    ): Map<StatementTransportEvent.Request, IsResponded> {
        val respondedRequestIds = outgoingEvents
            .filterIsInstance<StatementTransportEvent.Response>()
            .mapToSet { it.requestId }

        return incomingEvents.getRequests().associateWith { it.requestId in respondedRequestIds }
    }

    private fun submitRequest(request: StatementTransportEvent.Request) {
        launch {
            communicationTransport
                .submitRequest(request)
                .onSuccess {
                    failuresInARow.set(0)
                    stateMachine.onEvent(CommunicationStateEvent.RequestSent(request))

                    eventsFlow.emit(CommunicationSessionEvent.MessagesSentSuccessfully(request.messages))
                }
                .logFailure("Failed to submit request")
                .onFailure {
                    invalidateSession(it)
                    eventsFlow.emit(CommunicationSessionEvent.MessagesFailedToSend(request.messages, it))
                }
        }
    }

    private fun submitResponse(response: StatementTransportEvent.Response) {
        launch {
            communicationTransport
                .submitResponse(response)
                .onSuccess {
                    failuresInARow.set(0)
                    stateMachine.onEvent(CommunicationStateEvent.ResponseSent(response))
                }
                .logFailure("Failed to submit response")
                .onFailure {
                    invalidateSession(it)
                }
        }
    }

    private fun invalidateSession(error: Throwable) {
        failuresInARow.incrementAndGet()
        stateMachine.onEvent(CommunicationStateEvent.InvalidateSession(error))
    }

    private fun startPollingIncomingEvents() {
        incomingEventsPollingJob?.cancel()

        incomingEventsPollingJob = communicationTransport
            .subscribeIncoming()
            .onEach { eventsResult ->
                eventsResult
                    .onSuccess(::handleIncomingEvents)
                    .onFailure(::invalidateSession)
            }
            .launchIn(this@RealCommunicationSession)
    }

    private fun handleIncomingEvents(events: List<StatementTransportEvent>) {
        for (event in events) {
            when (event) {
                is StatementTransportEvent.Request -> {
                    stateMachine.onEvent(CommunicationStateEvent.RequestReceived(event))
                }

                is StatementTransportEvent.Response -> {
                    stateMachine.onEvent(CommunicationStateEvent.ResponseReceived(event))
                }
            }
        }
    }

    private fun stopPollingIncomingEvents() {
        incomingEventsPollingJob?.cancel()
        incomingEventsPollingJob = null
    }

    private fun handleIncomingRequest(request: StatementTransportEvent.Request) = launch {
        eventsFlow.emit(CommunicationSessionEvent.NewMessagesReceived(request.requestId, request.messages, onHandled = {}))
    }

    private fun handleRequestsInOrder() = launch {
        for (effect in requestsToHandle) {
            awaitHandled(effect.request)
                .onSuccess {
                    handlingFailuresInARow.set(0)
                    respond(effect)
                }
                .logFailure("Failed to handle an incoming request")
                .onFailure {
                    handlingFailuresInARow.incrementAndGet()
                    // The restart finds the request without a response and hands it over again.
                    stateMachine.onEvent(CommunicationStateEvent.InvalidateSession(it))
                }
        }
    }

    private suspend fun awaitHandled(request: StatementTransportEvent.Request): Result<Unit> {
        val handled = CompletableDeferred<Result<Unit>>()

        eventsFlow.subscriptionCount.first { it > 0 }
        eventsFlow.emit(
            CommunicationSessionEvent.NewMessagesReceived(request.requestId, request.messages, onHandled = { handled.complete(it) })
        )

        val listenerLeft = eventsFlow.subscriptionCount
            .filter { it == 0 }
            .map { Result.failure<Unit>(IllegalStateException("The listener left before handling the request")) }

        return merge(flow { emit(handled.await()) }, listenerLeft).first()
    }

    private fun respond(effect: CommunicationSideEffect.SubmitResponse) {
        if (responsePolicy.shouldRespond(effect.request.messages)) {
            submitResponse(effect.response)
        }
    }

    private fun handleIncomingResponse(messages: List<EncodedMessage>) = launch {
        eventsFlow.emit(CommunicationSessionEvent.ResponseReceived(messages))
    }

    private fun compactMessages(messages: List<EncodedMessage>) = launch {
        val compactor = checkNotNull(compactor) { "Compact side effect emitted without a compactor" }
        val compactableMessages = messages.filter(compactor::canCompact)
        if (compactableMessages.isEmpty()) {
            stateMachine.onEvent(CommunicationStateEvent.CompactionFailed)
            return@launch
        }

        compactor.compact(compactableMessages)
            .logFailure("Failed to compact messages")
            .onSuccess { batches ->
                stateMachine.onEvent(CommunicationStateEvent.CompactionCompleted(batches))
            }
            .onFailure {
                stateMachine.onEvent(CommunicationStateEvent.CompactionFailed)
            }
    }

    private fun handleMessagesCompacted(commit: EncodedMessage, originals: List<EncodedMessage>) = launch {
        eventsFlow.emit(CommunicationSessionEvent.MessagesCompacted(commit, originals))
    }

    private fun handleMessagesFoundOnServer(messages: List<EncodedMessage>) = launch {
        eventsFlow.emit(CommunicationSessionEvent.MessagesSentSuccessfully(messages))
    }

    private fun handleTooLargeMessage(message: EncodedMessage, maxAllowedSize: InformationSize) = launch {
        eventsFlow.emit(CommunicationSessionEvent.MessageIsTooLarge(message, maxAllowedSize))
    }

    override fun subscribeEvents() = eventsFlow.asSharedFlow()

    override fun sendMessage(message: EncodedMessage) {
        stateMachine.onEvent(CommunicationStateEvent.SubmitMessage(message))
    }

    override fun encrypt(data: ByteArray): ByteArray {
        return encryption.encrypt(data)
    }

    override fun generateSharedIncomingSessionValue(salt: ByteArray): ByteArray {
        return topics.incomingValue(salt)
    }

    override fun generateSharedOutgoingSessionValue(salt: ByteArray): ByteArray {
        return topics.outgoingValue(salt)
    }
}
