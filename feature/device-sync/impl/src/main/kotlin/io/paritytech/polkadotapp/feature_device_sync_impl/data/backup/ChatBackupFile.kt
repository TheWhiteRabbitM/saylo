package io.paritytech.polkadotapp.feature_device_sync_impl.data.backup

import io.paritytech.polkadotapp.common.data.encryption.MessageEncryption
import io.paritytech.polkadotapp.common.data.encryption.chaCha20Poly1305
import io.paritytech.polkadotapp.common.data.encryption.stretchPhrase
import io.paritytech.polkadotapp.common.domain.model.AeadKey
import io.paritytech.polkadotapp.feature_device_sync_api.domain.backup.ChatBackupException
import io.paritytech.polkadotapp.feature_device_sync_api.domain.backup.ChatBackupException.Reason
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.EOFException
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.security.SecureRandom
import java.text.Normalizer

/*
 * File layout: "SAYLOBAK", version byte, 16-byte salt, then records of [int length][sealed record].
 * A sealed record holds [int position][type byte][payload] under a key stretched from the password and the salt.
 * Positions and the closing END record make a cut, reordered or patched file fail instead of restoring in part.
 */
private val MAGIC = "SAYLOBAK".encodeToByteArray()
private const val VERSION = 1
private const val SALT_BYTES = 16
private const val RECORD_HEADER_BYTES = Int.SIZE_BYTES + 1
private const val MAX_SEALED_BYTES = 32 * 1024 * 1024

enum class ChatBackupRecordType(val code: Byte) { HEADER(1), DEVICE_KEY(2), SYNC(3), LOCAL_STATE(4), END(5) }

class ChatBackupRecord(val type: ChatBackupRecordType, val payload: ByteArray)

/** Key stretching is slow on purpose: build it off the main thread. */
class ChatBackupWriter(output: OutputStream, password: String) {
    private val output = DataOutputStream(output)
    private val encryption: MessageEncryption
    private var position = 0

    init {
        val salt = ByteArray(SALT_BYTES).also { SecureRandom().nextBytes(it) }
        encryption = encryptionFor(password, salt)
        this.output.write(MAGIC)
        this.output.writeByte(VERSION)
        this.output.write(salt)
    }

    fun write(type: ChatBackupRecordType, payload: ByteArray) {
        val record = ByteBuffer.allocate(RECORD_HEADER_BYTES + payload.size)
            .putInt(position++)
            .put(type.code)
            .put(payload)
            .array()
        val sealed = encryption.encrypt(record)
        // The reader refuses anything larger, so fail while the chats are still here.
        check(sealed.size <= MAX_SEALED_BYTES) { "Backup record too large: ${sealed.size} bytes" }

        output.writeInt(sealed.size)
        output.write(sealed)
    }

    fun finish() {
        write(ChatBackupRecordType.END, ByteArray(0))
        output.flush()
    }
}

class ChatBackupReader(input: InputStream, password: String) {
    private val input = DataInputStream(input)
    private val encryption: MessageEncryption
    private var position = 0

    init {
        val magic = ByteArray(MAGIC.size)
        val salt = ByteArray(SALT_BYTES)
        try {
            this.input.readFully(magic)
            if (!magic.contentEquals(MAGIC)) throw ChatBackupException(Reason.NOT_A_BACKUP)
            if (this.input.readUnsignedByte() != VERSION) throw ChatBackupException(Reason.NEWER_VERSION)
            this.input.readFully(salt)
        } catch (e: EOFException) {
            throw ChatBackupException(Reason.NOT_A_BACKUP, e)
        }
        encryption = encryptionFor(password, salt)
    }

    /** @return the next record, or null after the closing one. */
    fun next(): ChatBackupRecord? {
        val record = try {
            open(readSealed())
        } catch (e: EOFException) {
            throw ChatBackupException(Reason.DAMAGED, e)
        }
        if (record.type != ChatBackupRecordType.END) return record
        if (input.read() != -1) throw ChatBackupException(Reason.DAMAGED)
        return null
    }

    private fun readSealed(): ByteArray {
        val size = input.readInt()
        if (size !in 1..MAX_SEALED_BYTES) throw ChatBackupException(Reason.DAMAGED)
        return ByteArray(size).also { input.readFully(it) }
    }

    private fun open(sealed: ByteArray): ChatBackupRecord {
        val opened = runCatching { encryption.decrypt(sealed) }.getOrElse {
            // The very first record only fails on its own when the key is wrong.
            throw ChatBackupException(if (position == 0) Reason.WRONG_PASSWORD else Reason.DAMAGED, it)
        }
        if (opened.size < RECORD_HEADER_BYTES) throw ChatBackupException(Reason.DAMAGED)

        val buffer = ByteBuffer.wrap(opened)
        if (buffer.getInt() != position++) throw ChatBackupException(Reason.DAMAGED)
        val code = buffer.get()
        val type = ChatBackupRecordType.entries.firstOrNull { it.code == code } ?: throw ChatBackupException(Reason.NEWER_VERSION)

        return ChatBackupRecord(type, ByteArray(buffer.remaining()).also { buffer.get(it) })
    }
}

// The same password typed on another keyboard may be composed differently, hence the normalization.
private fun encryptionFor(password: String, salt: ByteArray): MessageEncryption {
    val normalized = Normalizer.normalize(password, Normalizer.Form.NFKC).encodeToByteArray()
    return MessageEncryption.chaCha20Poly1305(AeadKey.fromDerivedBytes(stretchPhrase(normalized, salt, AeadKey.SIZE_BYTES)))
}
