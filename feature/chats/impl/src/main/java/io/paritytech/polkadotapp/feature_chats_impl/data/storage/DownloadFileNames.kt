package io.paritytech.polkadotapp.feature_chats_impl.data.storage

import io.novasama.substrate_sdk_android.extensions.toHexString
import io.paritytech.polkadotapp.common.utils.sha256
import io.paritytech.polkadotapp.feature_chats_api.domain.model.ChatMessageId

internal const val DOWNLOADS_DIRECTORY = "downloads"

private val UNSAFE_FILE_NAME_CHARACTERS = Regex("[^A-Za-z0-9-]")

/** How the files of a message start, and those of no other: ids are free text, so they are hashed rather than cleaned up. */
internal fun downloadPrefixOf(messageId: ChatMessageId): String = "${messageId.encodeToByteArray().sha256().toHexString()}-"

/** Before names were hashed, ids that differ only in special characters could share this one. */
internal fun oldDownloadPrefixOf(messageId: ChatMessageId): String = "${messageId.replace(UNSAFE_FILE_NAME_CHARACTERS, "_")}-"
