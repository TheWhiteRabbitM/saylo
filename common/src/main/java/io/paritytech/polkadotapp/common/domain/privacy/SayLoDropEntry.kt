package io.paritytech.polkadotapp.common.domain.privacy

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

enum class SayLoDropPage { LEAVE, PICK_UP }

/** Which secret-drop page is open. Shared so that screens in any feature, onboarding included, can open one. */
@Singleton
class SayLoDropEntry @Inject constructor() {
    private val pageState = MutableStateFlow<SayLoDropPage?>(null)
    val page: StateFlow<SayLoDropPage?> = pageState.asStateFlow()

    fun open(page: SayLoDropPage) {
        pageState.value = page
    }

    fun close() {
        pageState.value = null
    }
}
