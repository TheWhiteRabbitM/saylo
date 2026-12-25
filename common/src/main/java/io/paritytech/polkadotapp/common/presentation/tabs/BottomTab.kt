package io.paritytech.polkadotapp.common.presentation.tabs

import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList

enum class BottomTab {
    CHATS,
    GROUPS,
    CALLS,
    WALLET,
    EXPLORE,
    SETTINGS;

    companion object {
        // SayLo is messaging and calls only: the payment (WALLET) and apps (EXPLORE) tabs are not offered.
        val availableEntries: ImmutableList<BottomTab> = listOf(CHATS, GROUPS, CALLS, SETTINGS).toImmutableList()
    }
}
