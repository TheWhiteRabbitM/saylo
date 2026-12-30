package io.paritytech.polkadotapp.feature_app_connect_impl.domain

/** The app on the other side, as Android knows it. [label] is chosen by that app and proves nothing. */
data class AppCaller(
    val packageName: String,
    val certificate: String,
    val label: String,
)

interface AppCallerResolver {
    /** Null when Android does not know the package or it has no signature. */
    fun resolve(packageName: String): AppCaller?
}
