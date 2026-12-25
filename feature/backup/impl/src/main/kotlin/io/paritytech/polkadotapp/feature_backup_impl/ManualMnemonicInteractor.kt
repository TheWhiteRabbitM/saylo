package io.paritytech.polkadotapp.feature_backup_impl

import java.util.concurrent.atomic.AtomicReference
import timber.log.Timber
import android.content.Context
import android.content.Intent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import dagger.hilt.android.qualifiers.ApplicationContext
import io.novasama.substrate_sdk_android.encrypt.mnemonic.MnemonicCreator
import io.paritytech.polkadotapp.common.utils.flatMap
import io.paritytech.polkadotapp.common.utils.runCancellableCatching
import io.paritytech.polkadotapp.feature_backup_impl.domain.InitWalletUseCase
import io.paritytech.polkadotapp.feature_backup_impl.domain.NewWallet
import javax.inject.Inject

interface ManualMnemonicInteractor {
    suspend fun restoreAccountWithEnteredMnemonic(words: String): Result<Unit>
}

class RealManualMnemonicInteractor @Inject constructor(
    private val initWallet: InitWalletUseCase,
    @ApplicationContext private val context: Context,
) : ManualMnemonicInteractor {
    override suspend fun restoreAccountWithEnteredMnemonic(words: String): Result<Unit> {
        val stage = AtomicReference("reading phrase")
        val started = System.currentTimeMillis()
        return runCancellableCatching { MnemonicCreator.fromWords(words.trim().lowercase().split(Regex("\\s+")).joinToString(" ")).entropy }
            .flatMap { initWallet(NewWallet.FromImportedPhrase(it)) { s -> stage.set(s) } }
            .onFailure { Timber.e(it, "Restore failed at stage ${stage.get()}") }
            .also { Timber.i("Restore finished in ${System.currentTimeMillis() - started} ms, success=${it.isSuccess}") }
    }
}
