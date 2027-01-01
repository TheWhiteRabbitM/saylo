package io.paritytech.polkadotapp.app.root.presentation.debug

import io.paritytech.polkadotapp.app.root.domain.debug.BulletinStoreTestUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import io.paritytech.polkadotapp.app.root.domain.debug.CollectLogsUseCase
import io.paritytech.polkadotapp.app.root.domain.debug.GetAddressUseCase
import io.paritytech.polkadotapp.app.root.domain.debug.GetWalletMnemonicUseCase
import io.paritytech.polkadotapp.app.root.domain.debug.PublishPagesUseCase
import io.paritytech.polkadotapp.app.root.domain.debug.RestartAppUseCase
import io.paritytech.polkadotapp.app.root.presentation.root.RootRouter
import io.paritytech.polkadotapp.chains.multiNetwork.connection.DirectConnection
import io.paritytech.polkadotapp.common.presentation.clipboard.ClipboardService
import io.paritytech.polkadotapp.common.presentation.screens.BaseViewModel
import io.paritytech.polkadotapp.app.BuildConfig
import io.paritytech.polkadotapp.common.utils.Urls
import io.paritytech.polkadotapp.common.utils.launchUnit
import io.paritytech.polkadotapp.feature_coinage_api.domain.debug.CoinageDebugSettings
import io.paritytech.polkadotapp.feature_dotns_api.domain.DotNsResolver
import io.paritytech.polkadotapp.feature_products_api.presentation.SpaBrowserPayload
import io.paritytech.polkadotapp.tools_jwt_auth_impl.data.store.JWTTokenStore
import kotlinx.coroutines.flow.MutableStateFlow
import androidx.lifecycle.viewModelScope
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import java.util.Optional
import javax.inject.Inject
import kotlin.jvm.optionals.getOrNull

@HiltViewModel
class DebugMenuViewModel @Inject constructor(
    private val clipboardService: ClipboardService,
    private val collectLogsUseCase: CollectLogsUseCase,
    private val getAddressUseCase: GetAddressUseCase,
    private val getWalletMnemonicUseCase: GetWalletMnemonicUseCase,
    private val router: RootRouter,
    private val dotNsResolver: DotNsResolver,
    private val jwtTokenStore: JWTTokenStore,
    private val coinageDebugSettings: CoinageDebugSettings,
    private val bulletinStoreTest: BulletinStoreTestUseCase,
    private val publishPages: PublishPagesUseCase,
    private val directConnection: Optional<DirectConnection>,
    private val restartApp: RestartAppUseCase,
) : BaseViewModel(), DebugMenuContract {
    override val state = MutableStateFlow(DebugMenuState(
            hasPages = publishPages.hasPages(),
            directConnectionEnabled = directConnection.getOrNull()?.isEnabled(),
        ))

    init {
        refreshJWTTokenState()
        refreshCoinageDebugWidgetsState()
        observeDirectChains()
    }

    override fun onBackClick() {
        router.back()
    }

    override fun onShareLogsClick() = launchUnit {
        state.update { it.copy(isSharingLogs = true) }

        collectLogsUseCase()
            .onFailure(::showError)

        state.update { it.copy(isSharingLogs = false) }
    }

    override fun onCopyWalletAccountClick() = launchUnit {
        clipboardService.setPrimaryClip(getAddressUseCase.wallet())
    }

    override fun onCopyWalletMnemonicClick() = launchUnit {
        if (BuildConfig.DEBUG) clipboardService.setPrimaryClip(getWalletMnemonicUseCase().words)
    }

    override fun onProductBotsClick() {
        router.openProductBotsManagement()
    }

    override fun onOpenSpaBrowserClick() {
        state.update { it.copy(showSpaBrowserDialog = true) }
    }

    override fun onSpaBrowserUrlEntered(url: String) {
        state.update { it.copy(showSpaBrowserDialog = false) }
        router.openSpaBrowser(SpaBrowserPayload.ByUrl(Urls.ensureHttpsProtocol(url)))
    }

    override fun onSpaBrowserDialogDismissed() {
        state.update { it.copy(showSpaBrowserDialog = false) }
    }

    override fun onBulletinTestClick() = launchUnit {
        state.update { it.copy(isTestingBulletin = true) }

        bulletinStoreTest()
            .onSuccess { hash ->
                clipboardService.setPrimaryClip(hash)
                showMessage("Bulletin OK, hash copiato: $hash")
            }
            .onFailure { showMessage("Bulletin test fallito: ${it.message}") }

        state.update { it.copy(isTestingBulletin = false) }
    }

    override fun onPublishPagesClick() = launchUnit {
        state.update { it.copy(isPublishingPages = true) }
        showMessage("Pubblicazione in corso, resta su questa schermata")

        publishPages()
            .onSuccess { links ->
                clipboardService.setPrimaryClip(links.joinToString("\n"))
                showMessage("Articoli su Polkadot, link copiati")
            }
            .onFailure { showMessage("Pubblicazione non riuscita: ${it.message}") }

        state.update { it.copy(isPublishingPages = false) }
    }

    override fun onClearDotNsCacheClick() = launchUnit {
        dotNsResolver.clearCache()
        showMessage("DotNs cache cleared")
    }

    override fun onClearJWTTokenClick() {
        jwtTokenStore.deleteToken()
        refreshJWTTokenState()
    }

    override fun onCoinageDebugWidgetsToggled(enabled: Boolean) = launchUnit {
        coinageDebugSettings.setWidgetsEnabled(enabled)
        state.update { it.copy(coinageDebugWidgetsEnabled = enabled) }
    }

    override fun onDirectConnectionToggled(enabled: Boolean) {
        directConnection.getOrNull()?.setEnabled(enabled)
        restartApp()
    }

    private fun observeDirectChains() {
        val connection = directConnection.getOrNull()?.takeIf { it.isEnabled() } ?: return

        connection.observeStatuses()
            .onEach { chains -> state.update { it.copy(directChains = chains.toImmutableList()) } }
            .launchIn(viewModelScope)
    }

    private fun refreshJWTTokenState() {
        state.update { it.copy(hasJWTToken = jwtTokenStore.fetchToken() != null) }
    }

    private fun refreshCoinageDebugWidgetsState() = launchUnit {
        val enabled = coinageDebugSettings.areWidgetsEnabled()
        state.update { it.copy(coinageDebugWidgetsEnabled = enabled) }
    }
}
