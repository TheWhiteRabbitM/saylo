package io.paritytech.polkadotapp.feature_chats_impl.domain.profile

import android.content.Context
import android.net.Uri
import dagger.hilt.android.qualifiers.ApplicationContext
import io.paritytech.polkadotapp.common.domain.model.AccountId
import io.paritytech.polkadotapp.common.utils.runCancellableCatching
import io.paritytech.polkadotapp.feature_chats_api.domain.profile.MyProfilePhoto
import io.paritytech.polkadotapp.feature_chats_api.domain.profile.SayLoPhotoRepository
import io.paritytech.polkadotapp.feature_chats_impl.domain.groups.hex
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.util.Base64
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/** Our own photo, which contacts already received its current revision, and the photos contacts sent us. */
@Singleton
class SayLoPhotoStore @Inject constructor(
    @ApplicationContext context: Context,
    private val images: SayLoPhotoImages,
) : SayLoPhotoRepository {
    class Pending(val photo: ByteArray, val revision: Int)

    private val prefs = context.getSharedPreferences("saylo_photo", Context.MODE_PRIVATE)
    private val folder = File(context.filesDir, "contact_photos")

    private val myPhoto = MutableStateFlow(readMyPhoto())
    private val contactPhotos = MutableStateFlow(readContactPhotos())

    override fun observeMyPhoto(): Flow<MyProfilePhoto> = myPhoto.asStateFlow()

    override suspend fun shrink(image: Uri): Result<ByteArray> = withContext(Dispatchers.Default) {
        runCancellableCatching { images.shrink(image) }
    }

    @Synchronized
    override fun setMyPhoto(photo: ByteArray?) = save(photo, followed = null)

    @Synchronized
    override fun useAppPhoto() {
        val offered = readPhoto(KEY_OFFERED) ?: return
        save(offered, followed = prefs.getString(KEY_OFFERED_PACKAGE, null))
    }

    @Synchronized
    override fun onAppPhoto(packageName: String, label: String, photo: ByteArray) {
        if (photo.isNotEmpty() && !images.isPhoto(photo)) return

        val offered = photo.takeIf { it.isNotEmpty() }
        prefs.edit()
            .putString(KEY_OFFERED, offered?.toBase64())
            .putString(KEY_OFFERED_PACKAGE, packageName)
            .putString(KEY_OFFERED_LABEL, label)
            .apply()

        if (prefs.getString(KEY_FOLLOWED, null) == packageName) save(offered, packageName) else myPhoto.value = readMyPhoto()
    }

    @Synchronized
    override fun onAppDisconnected(packageName: String) {
        val editor = prefs.edit()
        if (prefs.getString(KEY_OFFERED_PACKAGE, null) == packageName) {
            editor.remove(KEY_OFFERED).remove(KEY_OFFERED_PACKAGE).remove(KEY_OFFERED_LABEL)
        }
        if (prefs.getString(KEY_FOLLOWED, null) == packageName) editor.remove(KEY_FOLLOWED)
        editor.apply()
        myPhoto.value = readMyPhoto()
    }

    fun observeContactPhotos(): StateFlow<Map<String, String>> = contactPhotos.asStateFlow()

    /** Address of the photo this contact sent us. */
    fun photoOf(contact: AccountId): String? = contactPhotos.value[contact.hex()]

    /** What this contact does not have yet, or null. */
    @Synchronized
    fun pendingFor(contact: AccountId): Pending? {
        val revision = prefs.getInt(KEY_REVISION, 0)
        val announced = readAnnounced()[contact.hex()] ?: 0
        val photo = readPhoto(KEY_MINE)
        val hasNothingToRemove = photo == null && announced == 0

        return if (announced >= revision || hasNothingToRemove) null else Pending(photo ?: ByteArray(0), revision)
    }

    @Synchronized
    fun markAnnounced(contact: AccountId, revision: Int) = writeAnnounced(readAnnounced() + (contact.hex() to revision))

    /** They don't know about us, for instance after a reinstall, so they have lost our photo too. */
    @Synchronized
    fun forgetAnnounced(contact: AccountId) = writeAnnounced(readAnnounced() - contact.hex())

    @Synchronized
    fun onPhotoReceived(contact: AccountId, photo: ByteArray) {
        if (photo.isNotEmpty() && !images.isPhoto(photo)) return

        val key = contact.hex()
        val old = filesOf(key)
        if (photo.isEmpty()) {
            contactPhotos.update { it - key }
        } else {
            // A new name each time, or the image cache would keep showing the old photo.
            folder.mkdirs()
            val unfinished = File(folder, UUID.randomUUID().toString())
            val file = File(folder, "$key$NAME_SEPARATOR${UUID.randomUUID()}")
            unfinished.writeBytes(photo)
            check(unfinished.renameTo(file)) { "The photo could not be saved" }
            contactPhotos.update { it + (key to file.address()) }
        }
        old.forEach { it.delete() }
    }

    private fun save(photo: ByteArray?, followed: String?) {
        val editor = prefs.edit().putString(KEY_FOLLOWED, followed)
        if (!photo.contentEquals(readPhoto(KEY_MINE))) {
            editor.putString(KEY_MINE, photo?.toBase64()).putInt(KEY_REVISION, prefs.getInt(KEY_REVISION, 0) + 1)
        }
        editor.apply()
        myPhoto.value = readMyPhoto()
    }

    private fun readMyPhoto() = MyProfilePhoto(
        photo = readPhoto(KEY_MINE),
        isFromApp = prefs.getString(KEY_FOLLOWED, null) != null,
        offeredBy = prefs.getString(KEY_OFFERED_LABEL, null)?.takeIf { prefs.getString(KEY_OFFERED, null) != null },
    )

    private fun readPhoto(key: String): ByteArray? = prefs.getString(key, null)?.let { Base64.getDecoder().decode(it) }

    private fun readContactPhotos(): Map<String, String> = folder.listFiles().orEmpty()
        .filter { NAME_SEPARATOR in it.name }
        .associate { it.name.substringBefore(NAME_SEPARATOR) to it.address() }

    private fun filesOf(key: String): List<File> = folder.listFiles().orEmpty().filter { it.name.startsWith(key + NAME_SEPARATOR) }

    private fun File.address(): String = "file://$absolutePath"

    private fun readAnnounced(): Map<String, Int> {
        val json = JSONObject(prefs.getString(KEY_ANNOUNCED, null) ?: "{}")
        return json.keys().asSequence().associateWith { json.getInt(it) }
    }

    private fun writeAnnounced(announced: Map<String, Int>) =
        prefs.edit().putString(KEY_ANNOUNCED, JSONObject(announced).toString()).apply()

    private fun ByteArray.toBase64(): String = Base64.getEncoder().encodeToString(this)

    private companion object {
        const val NAME_SEPARATOR = "_"
        const val KEY_MINE = "mine"
        const val KEY_REVISION = "revision"
        const val KEY_FOLLOWED = "followed_package"
        const val KEY_OFFERED = "offered"
        const val KEY_OFFERED_PACKAGE = "offered_package"
        const val KEY_OFFERED_LABEL = "offered_label"
        const val KEY_ANNOUNCED = "announced"
    }
}
