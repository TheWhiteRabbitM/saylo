package io.paritytech.polkadotapp.feature_chats_impl.domain.telegram

import io.paritytech.polkadotapp.common.presentation.AppLifecycleObserver
import io.paritytech.polkadotapp.common.presentation.subscribeIsForeground
import io.paritytech.polkadotapp.common.utils.flatMap
import io.paritytech.polkadotapp.feature_chats_api.domain.telegram.TelegramProblem
import io.paritytech.polkadotapp.feature_chats_impl.data.telegram.TelegramApiException
import io.paritytech.polkadotapp.feature_chats_impl.data.telegram.TelegramBotApi
import io.paritytech.polkadotapp.feature_chats_impl.data.telegram.TelegramLinkStore
import io.paritytech.polkadotapp.feature_chats_impl.data.telegram.TelegramUpdate
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import timber.log.Timber
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/** The only place that asks Telegram for news: two at once would take messages from each other. */
@Singleton
class TelegramReceiver @Inject constructor(
    private val store: TelegramLinkStore,
    private val api: TelegramBotApi,
    private val inbox: TelegramInbox,
    private val appLifecycleObserver: AppLifecycleObserver,
) {
    private val problemState = MutableStateFlow<TelegramProblem?>(null)

    val problem: StateFlow<TelegramProblem?> = problemState.asStateFlow()

    suspend fun receiveWhileOpen() {
        val token = store.link.map { it.bot?.token }.distinctUntilChanged()

        combine(token, appLifecycleObserver.subscribeIsForeground()) { current, isOpen -> current.takeIf { isOpen } }
            .distinctUntilChanged()
            .collectLatest { current ->
                problemState.value = null
                if (current != null) receive(current)
            }
    }

    private suspend fun receive(token: String) {
        while (true) {
            val outcome = refreshBot(token).flatMap { receiveOnce(token) }
            val error = outcome.exceptionOrNull()
            problemState.value = error?.toProblem()

            if (error != null) {
                if (problemState.value == TelegramProblem.TOKEN_REFUSED) return
                Timber.w(error, "Telegram news not received")
                delay((error as? TelegramApiException.Refused)?.retryAfter ?: PAUSE_AFTER_FAILURE)
            }
        }
    }

    /** Secretary Mode is turned on in BotFather, which tells nobody: it has to be looked up. */
    private suspend fun refreshBot(token: String): Result<Unit> {
        if (store.link.value.bot?.canConnectToProfile == true) return Result.success(Unit)

        return api.getMe(token).map { me ->
            store.update { link ->
                if (link.bot?.token != token) link
                else link.copy(bot = link.bot.copy(username = me.username, canConnectToProfile = me.canConnectToProfile))
            }
        }
    }

    private suspend fun receiveOnce(token: String): Result<Unit> {
        val link = store.link.value
        val wait = if (link.bot?.canConnectToProfile == true) LONG_WAIT else SHORT_WAIT

        return api.getUpdates(token, link.nextUpdateId, wait).flatMap { updates -> takeIn(token, updates) }
    }

    // Asking for the next update tells Telegram to forget this one, so it has to be stored before that.
    private suspend fun takeIn(token: String, updates: List<TelegramUpdate>): Result<Unit> {
        updates.forEach { update ->
            if (store.link.value.bot?.token != token) return Result.success(Unit)
            if (update.content == null) Timber.w("Telegram update skipped: not understood")

            val taken = update.content?.let { inbox.receive(it) } ?: Result.success(Unit)
            if (taken.isFailure) return taken
            store.update { if (it.bot?.token == token) it.copy(nextUpdateId = update.id + 1) else it }
        }
        return Result.success(Unit)
    }

    private fun Throwable.toProblem(): TelegramProblem? = when (this) {
        is TelegramApiException.Refused -> when (code) {
            UNAUTHORIZED, NOT_FOUND -> TelegramProblem.TOKEN_REFUSED
            CONFLICT -> TelegramProblem.USED_ELSEWHERE
            else -> TelegramProblem.NO_NETWORK
        }
        is TelegramApiException -> TelegramProblem.NO_NETWORK
        else -> null
    }

    private companion object {
        const val UNAUTHORIZED = 401
        const val NOT_FOUND = 404
        const val CONFLICT = 409
        val LONG_WAIT: Duration = 50.seconds
        val SHORT_WAIT: Duration = 3.seconds
        val PAUSE_AFTER_FAILURE: Duration = 10.seconds
    }
}
