package io.paritytech.polkadotapp.feature_app_connect_api.domain

import kotlinx.coroutines.flow.Flow

interface ConnectedAppsRepository {
    fun observe(): Flow<List<ConnectedApp>>

    fun find(packageName: String, certificate: String): ConnectedApp?

    /** Replaces an earlier entry with the same package name. */
    fun connect(app: ConnectedApp)

    fun disconnect(packageName: String)
}
