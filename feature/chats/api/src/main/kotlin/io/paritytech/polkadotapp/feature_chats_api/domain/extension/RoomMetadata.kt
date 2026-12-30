package io.paritytech.polkadotapp.feature_chats_api.domain.extension

data class RoomMetadata(
    val name: String?,
    val icon: String?,
)

class DefaultRoomMetadata(
    val name: String,
    val icon: String?,
)
