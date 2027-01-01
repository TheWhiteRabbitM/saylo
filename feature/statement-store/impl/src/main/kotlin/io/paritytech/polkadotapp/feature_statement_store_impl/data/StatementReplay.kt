package io.paritytech.polkadotapp.feature_statement_store_impl.data

import io.paritytech.polkadotapp.feature_statement_store_api.data.StatementsPage
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

// The light client tells its peers about a new topic within a second, and they look at it within another.
private val FIRST_ARRIVAL_LIMIT = 4.seconds
private val QUIET_TIME = 700.milliseconds
private val REPLAY_LIMIT = 10.seconds

/**
 * A light client keeps no statements: it calls a subscription complete at once, with an empty page, and its
 * peers send what they store a moment later. Here the subscription is complete once those have stopped arriving.
 */
internal fun Flow<Result<StatementsPage>>.completedByReplay(): Flow<Result<StatementsPage>> = channelFlow {
    val arrivals = Channel<Unit>(Channel.CONFLATED)
    var isStarted = false

    collect { page ->
        if (!isStarted) {
            isStarted = true
            launch {
                withTimeoutOrNull(REPLAY_LIMIT) { arrivals.awaitQuiet() }
                send(Result.success(StatementsPage(statements = emptyList(), isComplete = true)))
            }
        }

        page.onSuccess { if (it.statements.isNotEmpty()) arrivals.trySend(Unit) }
        send(page.map { StatementsPage(statements = it.statements, isComplete = false) })
    }
}

private suspend fun Channel<Unit>.awaitQuiet() {
    withTimeoutOrNull(FIRST_ARRIVAL_LIMIT) { receive() } ?: return
    while (withTimeoutOrNull(QUIET_TIME) { receive() } != null) Unit
}
