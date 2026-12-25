package io.paritytech.polkadotapp.feature_chats_api.domain.model

/**
 * SayLo group messages travel as ordinary text on each member's 1:1 chat. The text holds a
 * human-readable line for clients without group support, then this marker and the envelope.
 */
const val SAYLO_GROUP_MARKER = "\u2063SLG1:"

fun isSayLoGroupEnvelope(text: String): Boolean = text.contains(SAYLO_GROUP_MARKER)
