package io.paritytech.polkadotapp.feature_chats_impl.presentation.list.compose.components

import androidx.compose.runtime.Composable
import io.paritytech.polkadotapp.design.components.badge.NumberBadge

@Composable
internal fun UnreadBadge(
    count: Int
) {
    NumberBadge(number = count)
}
