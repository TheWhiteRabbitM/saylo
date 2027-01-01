package io.paritytech.polkadotapp.feature_app_connect_impl.presentation

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.net.Uri
import android.os.Bundle
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import io.paritytech.polkadotapp.common.utils.blake2b256
import io.paritytech.polkadotapp.feature_app_connect_api.domain.AppPermission
import io.paritytech.polkadotapp.feature_app_connect_impl.domain.AppConnectInteractor
import io.paritytech.polkadotapp.feature_app_connect_impl.domain.FeedResult
import io.paritytech.polkadotapp.feature_app_connect_impl.domain.NetworkFeesInteractor
import io.paritytech.polkadotapp.feature_app_connect_impl.domain.PublishFeedInteractor
import kotlinx.coroutines.runBlocking

/** Tells an app whether it is still connected, and does for it what the user allowed. */
class AppConnectProvider : ContentProvider() {
    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface Dependencies {
        fun appConnectInteractor(): AppConnectInteractor

        fun publishFeedInteractor(): PublishFeedInteractor

        fun networkFeesInteractor(): NetworkFeesInteractor
    }

    override fun onCreate(): Boolean = true

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle? {
        val dependencies = EntryPointAccessors.fromApplication(requireNotNull(context), Dependencies::class.java)

        // Android checks that callingPackage belongs to whoever is calling.
        return when (method) {
            AppConnectContract.METHOD_STATUS -> status(dependencies.appConnectInteractor().permissions(callingPackage))
            AppConnectContract.METHOD_PUBLISH_FEED -> publish(dependencies.publishFeedInteractor(), callingPackage, extras)
            AppConnectContract.METHOD_STORE_MEDIA -> storeMedia(dependencies.publishFeedInteractor(), callingPackage, extras)
            AppConnectContract.METHOD_NETWORK_FEES -> payFees(dependencies.networkFeesInteractor(), callingPackage, extras)
            else -> null
        }
    }

    private fun status(permissions: Set<AppPermission>?) = Bundle().apply {
        putBoolean(AppConnectContract.STATUS_CONNECTED, permissions != null)
        putStringArray(AppConnectContract.STATUS_PERMISSIONS, permissions.orEmpty().map { it.key }.toTypedArray())
    }

    private fun publish(interactor: PublishFeedInteractor, caller: String?, extras: Bundle?): Bundle {
        // Reading extras made by another app can throw.
        val (feed, basedOn, profilePhoto) = runCatching {
            listOf(AppConnectContract.FEED, AppConnectContract.FEED_BASED_ON, AppConnectContract.FEED_PROFILE_PHOTO).map { extras?.getByteArray(it) }
        }.getOrDefault(listOf(null, null, null))
        val result = runBlocking { interactor.publish(caller, feed, basedOn, profilePhoto) }

        return Bundle().apply {
            putBoolean(AppConnectContract.FEED_PUBLISHED, result == FeedResult.DONE)
            putString(AppConnectContract.FEED_ERROR, result.error)
        }
    }

    private fun storeMedia(interactor: PublishFeedInteractor, caller: String?, extras: Bundle?): Bundle {
        val media = runCatching { extras?.getByteArray(AppConnectContract.MEDIA) }.getOrNull()
        val (result, detail) = runBlocking { interactor.storeMedia(caller, media) }

        return Bundle().apply {
            putBoolean(AppConnectContract.MEDIA_STORED, result == FeedResult.DONE)
            if (result == FeedResult.DONE) putByteArray(AppConnectContract.MEDIA_HASH, media?.blake2b256())
            putString(AppConnectContract.MEDIA_ERROR, result.error)
            putString(AppConnectContract.MEDIA_DETAIL, detail)
        }
    }

    private fun payFees(interactor: NetworkFeesInteractor, caller: String?, extras: Bundle?): Bundle {
        val account = runCatching { extras?.getByteArray(AppConnectContract.FEES_ACCOUNT) }.getOrNull()
        val result = runBlocking { interactor.ensureFunded(caller, account) }

        return Bundle().apply {
            putBoolean(AppConnectContract.FEES_READY, result == FeedResult.DONE)
            putString(AppConnectContract.FEES_ERROR, result.error)
        }
    }

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor? = null

    override fun getType(uri: Uri): String? = null

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0

    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0
}
