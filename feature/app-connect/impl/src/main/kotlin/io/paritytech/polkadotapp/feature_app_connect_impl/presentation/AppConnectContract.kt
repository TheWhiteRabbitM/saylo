package io.paritytech.polkadotapp.feature_app_connect_impl.presentation

/** What other apps rely on. Documented in docs/sign-in-with-saylo.md: changing a value breaks them. */
object AppConnectContract {
    const val VERSION = 1

    const val EXTRA_PERMISSIONS = "permissions"

    const val RESULT_VERSION = "version"
    const val RESULT_USERNAME = "username"
    const val RESULT_ACCOUNT_ID = "account_id"
    const val RESULT_PERMISSIONS = "permissions"
    const val RESULT_ERROR = "error"

    const val ERROR_DENIED = "denied"
    const val ERROR_NO_ACCOUNT = "no_account"

    const val METHOD_STATUS = "status"
    const val STATUS_CONNECTED = "connected"
    const val STATUS_PERMISSIONS = "permissions"

    const val METHOD_PUBLISH_FEED = "publish_feed"
    const val FEED = "feed"
    const val FEED_BASED_ON = "based_on"
    const val FEED_PROFILE_PHOTO = "profile_photo"
    const val FEED_PUBLISHED = "published"
    const val FEED_ERROR = "error"

    const val METHOD_STORE_MEDIA = "store_media"
    const val MEDIA = "media"
    const val MEDIA_STORED = "stored"
    const val MEDIA_HASH = "hash"
    const val MEDIA_ERROR = "error"
    const val MEDIA_DETAIL = "detail"

    const val METHOD_NETWORK_FEES = "network_fees"
    const val FEES_ACCOUNT = "account"
    const val FEES_READY = "ready"
    const val FEES_ERROR = "error"
}
