package io.paritytech.polkadotapp.feature_chats_impl.domain.groups.invite

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

/** The invite link just opened, until the user has said what to do with it. */
@Singleton
class SayLoJoinInbox @Inject constructor() {
    private val state = MutableStateFlow<SayLoGroupLink?>(null)
    val link: StateFlow<SayLoGroupLink?> = state.asStateFlow()

    fun open(link: SayLoGroupLink) {
        state.value = link
    }

    fun close() {
        state.value = null
    }
}
