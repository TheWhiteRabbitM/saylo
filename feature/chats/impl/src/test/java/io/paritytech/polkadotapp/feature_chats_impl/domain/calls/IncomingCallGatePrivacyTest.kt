package io.paritytech.polkadotapp.feature_chats_impl.domain.calls

import io.mockk.every
import io.mockk.mockk
import io.paritytech.polkadotapp.common.domain.privacy.SayLoPrivacy
import io.paritytech.polkadotapp.common.domain.privacy.SayLoSessionMode
import io.paritytech.polkadotapp.common.domain.model.intoAccountId
import io.paritytech.polkadotapp.feature_chats_api.domain.model.ChatId
import io.paritytech.polkadotapp.feature_chats_impl.data.repository.ChatMessageRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

class IncomingCallGatePrivacyTest {
    private val repository: ChatMessageRepository = mockk {
        every { subscribeMessages(any(), any(), any(), any(), any()) } returns flowOf(emptyList())
    }

    @Test
    fun `the phone rings in every mode except under the panic PIN`() = runTest {
        val rings = SayLoSessionMode.entries.associateWith { mode ->
            val privacy = mockk<SayLoPrivacy> { every { this@mockk.mode } returns MutableStateFlow(mode) }
            RealIncomingCallGate(repository, privacy).shouldRing(ChatId.fromContact(ByteArray(32).intoAccountId()), "offer")
        }

        assertEquals(SayLoSessionMode.entries.associateWith { it != SayLoSessionMode.DECOY }, rings)
    }
}
