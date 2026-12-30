package io.paritytech.polkadotapp.feature_calls_impl.state

import io.paritytech.polkadotapp.feature_calls_api.domain.models.ActiveCallState

enum class CallDetail { Reconnecting, NoAnswer }

data class TrackedCall(
    val call: ActiveCallState,
    val detail: CallDetail?,
)
