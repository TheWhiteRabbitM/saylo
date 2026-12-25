package io.paritytech.polkadotapp.common.presentation.privacy

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import io.paritytech.polkadotapp.common.domain.privacy.SayLoDropEntry

@EntryPoint
@InstallIn(SingletonComponent::class)
interface SayLoDropEntryPoint {
    fun sayLoDropEntry(): SayLoDropEntry
}

@Composable
fun rememberSayLoDropEntry(): SayLoDropEntry {
    val context = LocalContext.current.applicationContext
    return remember(context) {
        EntryPointAccessors.fromApplication(context, SayLoDropEntryPoint::class.java).sayLoDropEntry()
    }
}
