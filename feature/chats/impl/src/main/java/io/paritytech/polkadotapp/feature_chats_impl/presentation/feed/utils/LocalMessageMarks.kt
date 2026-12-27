package io.paritytech.polkadotapp.feature_chats_impl.presentation.feed.utils

import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.staticCompositionLocalOf
import io.paritytech.polkadotapp.feature_chats_api.domain.model.ChatMessageId
import io.paritytech.polkadotapp.feature_chats_impl.domain.lifecycle.MessageMark
import kotlinx.collections.immutable.ImmutableMap
import kotlinx.collections.immutable.persistentMapOf

val LocalMessageMarks = compositionLocalOf<ImmutableMap<ChatMessageId, MessageMark>> { persistentMapOf() }

/** Names of the authors, only in groups. */
val LocalMessageAuthors = compositionLocalOf<ImmutableMap<ChatMessageId, String>> { persistentMapOf() }

val LocalViewOnceOpener = staticCompositionLocalOf<(ChatMessageId) -> Unit> { {} }
