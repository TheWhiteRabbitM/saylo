package io.paritytech.polkadotapp.feature_app_connect_api.domain

/** An app the user let in. It is recognised by package name and signing certificate together, never by its name alone. */
data class ConnectedApp(
    val packageName: String,
    val certificate: String,
    val label: String,
    val permissions: Set<AppPermission>,
)
