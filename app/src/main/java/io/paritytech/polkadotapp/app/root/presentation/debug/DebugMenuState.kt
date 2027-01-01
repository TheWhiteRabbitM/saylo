package io.paritytech.polkadotapp.app.root.presentation.debug

import androidx.compose.runtime.Immutable
import io.paritytech.polkadotapp.chains.multiNetwork.connection.DirectChainStatus
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf

@Immutable
data class DebugMenuState(
    val isSharingLogs: Boolean = false,
    val isTestingBulletin: Boolean = false,
    val hasPages: Boolean = false,
    val isPublishingPages: Boolean = false,
    val showSpaBrowserDialog: Boolean = false,
    val hasJWTToken: Boolean = false,
    val coinageDebugWidgetsEnabled: Boolean = true,
    /** Null when this build has no direct connection. */
    val directConnectionEnabled: Boolean? = null,
    val directChains: ImmutableList<DirectChainStatus> = persistentListOf(),
)
