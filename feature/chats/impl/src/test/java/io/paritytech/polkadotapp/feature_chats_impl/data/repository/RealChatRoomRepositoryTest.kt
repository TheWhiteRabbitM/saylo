package io.paritytech.polkadotapp.feature_chats_impl.data.repository

import io.mockk.every
import io.mockk.mockk
import io.paritytech.polkadotapp.database.dao.ChatRoomDao
import io.paritytech.polkadotapp.database.model.ChatRoomLocal
import io.paritytech.polkadotapp.feature_chats_api.domain.model.ChatId
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class RealChatRoomRepositoryTest {
    private val dao: ChatRoomDao = mockk()
    private val repository = RealChatRoomRepository(dao)

    @Test
    fun `a renamed room is followed and a closed one keeps its last name`() = runBlocking<Unit> {
        every { dao.subscribeRoom(any()) } returns flowOf(room("Before"), room("After"), null)

        val names = repository.subscribeRoomMetadata(ChatId.forExtensionRoom("groups", "1")).toList().map { it.name }

        assertEquals(listOf("Before", "After"), names)
    }

    private fun room(name: String) = ChatRoomLocal(id = byteArrayOf(1), createdAt = 0, name = name, icon = null)
}
