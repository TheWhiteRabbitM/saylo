package io.paritytech.polkadotapp.feature_chats_impl.presentation.feed.voice

import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import io.paritytech.polkadotapp.feature_chats_impl.data.voice.VoiceRecorder
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.File
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalCoroutinesApi::class)
class VoiceRecordingControllerTest {
    private val file = File("voice.m4a")
    private val recorder: VoiceRecorder = mockk(relaxed = true) {
        every { start() } returns Result.success(Unit)
        every { stop() } returns file
    }
    private val controller = VoiceRecordingController(recorder)

    @Test
    fun `counts the time and stops once`() = runTest {
        controller.start(backgroundScope)
        advanceTimeBy(3.seconds)
        runCurrent()

        assertEquals(3.seconds, controller.state.value?.elapsed)
        assertEquals(file, controller.finish())
        assertEquals(file, controller.finish())
        verify(exactly = 1) { recorder.stop() }
    }

    @Test
    fun `stops by itself at the limit and keeps the recording`() = runTest {
        controller.start(backgroundScope)
        advanceTimeBy(11.minutes)
        runCurrent()

        assertEquals(10.minutes, controller.state.value?.elapsed)
        assertEquals(false, controller.state.value?.isCapturing)
        assertEquals(file, controller.finish())
    }

    @Test
    fun `discarding leaves nothing to send`() = runTest {
        controller.start(backgroundScope)
        controller.discard()

        assertNull(controller.state.value)
        assertNull(controller.finish())
        verify { recorder.discard() }
    }

    @Test
    fun `a microphone that fails to open shows no recording`() = runTest {
        every { recorder.start() } returns Result.failure(IllegalStateException())

        controller.start(backgroundScope)

        assertNull(controller.state.value)
    }
}
