package io.paritytech.polkadotapp.feature_app_connect_api.domain

/** What an app may do besides knowing who the user is. [key] is what apps ask for: changing it breaks them. */
enum class AppPermission(val key: String) {
    PUBLIC_FEED("public_feed"),
    NETWORK_FEES("network_fees");

    companion object {
        fun fromKeys(keys: Collection<String>): Set<AppPermission> = entries.filterTo(mutableSetOf()) { it.key in keys }
    }
}
