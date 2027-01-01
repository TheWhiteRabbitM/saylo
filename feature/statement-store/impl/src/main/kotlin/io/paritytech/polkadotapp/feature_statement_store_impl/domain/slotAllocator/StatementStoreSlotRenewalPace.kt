package io.paritytech.polkadotapp.feature_statement_store_impl.domain.slotAllocator

import kotlinx.coroutines.delay
import java.security.SecureRandom
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.random.asKotlinRandom
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeMark
import kotlin.time.TimeSource

/** Keeps the slots of one person apart on chain, so that nobody can tell that they belong together. */
@Singleton
class StatementStoreSlotRenewalPace internal constructor(private val timeSource: TimeSource) {
    @Inject
    constructor() : this(TimeSource.Monotonic)

    private val random = SecureRandom().asKotlinRandom()

    @Volatile
    private var nextTurn: TimeMark? = null

    fun onSubmitted() {
        nextTurn = timeSource.markNow() + random.nextLong(MIN_GAP.inWholeMilliseconds, MAX_GAP.inWholeMilliseconds).milliseconds
    }

    /** Returns when a few random seconds have passed since the last submission, whoever made it. */
    suspend fun awaitTurn() {
        var wait = untilNextTurn()
        while (wait > Duration.ZERO) {
            delay(wait)
            wait = untilNextTurn()
        }
    }

    private fun untilNextTurn(): Duration = nextTurn?.let { -it.elapsedNow() } ?: Duration.ZERO

    internal companion object {
        val MIN_GAP = 3.seconds
        val MAX_GAP = 20.seconds
    }
}
