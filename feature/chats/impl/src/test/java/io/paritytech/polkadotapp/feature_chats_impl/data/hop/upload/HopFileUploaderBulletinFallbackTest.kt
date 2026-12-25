package io.paritytech.polkadotapp.feature_chats_impl.data.hop.upload

import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.paritytech.polkadotapp.feature_chats_impl.data.hop.NODE_B
import io.paritytech.polkadotapp.feature_chats_impl.data.hop.transfer.RetryableTransferException
import io.paritytech.polkadotapp.feature_chats_impl.data.hop.transfer.TransferCancelledException
import io.paritytech.polkadotapp.feature_chats_impl.domain.hop.FileUpload
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Before
import org.junit.Test

class HopFileUploaderBulletinFallbackTest {
    private val uploads = MockedSessionUploads()
    private val hopError = RetryableTransferException("server down")

    @Before
    fun setUp() = runBlocking<Unit> {
        uploads.withUploadAllowed()
        uploads.withFileBytes(SMALL_FILE)
        every { uploads.bulletinBlobStore.fit(any(), any()) } answers { firstArg() }
        coEvery { uploads.bulletinBlobStore.store(any(), any()) } returns STORED_ID
    }

    @Test
    fun `a photo is stored on Bulletin after two failures and still names its HOP server`() = runBlocking<Unit> {
        uploads.withFailingSession(hopError)

        uploads.upload(photo(failures = 2))

        val sent = uploads.sentAttachment()
        assertEquals(NODE_B, sent.nodeUrl)
        assertArrayEquals(STORED_ID, sent.identifier.value)
    }

    @Test
    fun `a photo is retried on HOP before Bulletin is used`() = runBlocking<Unit> {
        uploads.withFailingSession(hopError)

        assertFailsWith(hopError, photo(failures = 1))
    }

    @Test
    fun `a video never falls back to Bulletin`() = runBlocking<Unit> {
        uploads.withFileSize(SMALL_FILE)
        uploads.withFailingSession(hopError)

        assertFailsWith(hopError, fileUpload(uri = uploads.fileUri, mimeType = VIDEO_MP4, nodeUrl = NODE_B, attemptCount = 5))
    }

    @Test
    fun `a cancelled upload never falls back to Bulletin`() = runBlocking<Unit> {
        val cancelled = TransferCancelledException()
        uploads.withFailingSession(cancelled)

        assertFailsWith(cancelled, photo(failures = 5))
    }

    @Test
    fun `the HOP error is reported when Bulletin fails too, so the upload is retried`() = runBlocking<Unit> {
        uploads.withFailingSession(hopError)
        coEvery { uploads.bulletinBlobStore.store(any(), any()) } throws IllegalStateException("no slot")

        assertSame(hopError, runCatching { uploads.upload(photo(failures = 2)) }.exceptionOrNull())
    }

    @Test
    fun `Bulletin is not used when HOP works`() = runBlocking<Unit> {
        uploads.withSuccessfulSession()

        uploads.upload(photo(failures = 5))

        assertEquals(1, uploads.submitCount)
        coVerify(exactly = 0) { uploads.bulletinBlobStore.store(any(), any()) }
    }

    private suspend fun assertFailsWith(expected: Throwable, upload: FileUpload) {
        assertSame(expected, runCatching { uploads.upload(upload) }.exceptionOrNull())
        coVerify(exactly = 0) { uploads.bulletinBlobStore.store(any(), any()) }
    }

    private fun photo(failures: Int) =
        fileUpload(uri = uploads.fileUri, mimeType = IMAGE_JPEG, nodeUrl = NODE_B, attemptCount = failures)

    private companion object {
        const val SMALL_FILE = 1_000
        val STORED_ID = ByteArray(32) { 9 }
    }
}
