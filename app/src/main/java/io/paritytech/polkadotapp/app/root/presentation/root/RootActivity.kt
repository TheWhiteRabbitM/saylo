package io.paritytech.polkadotapp.app.root.presentation.root

import io.paritytech.polkadotapp.common.utils.isEnabled
import io.paritytech.polkadotapp.common.utils.FeatureOption
import io.paritytech.polkadotapp.feature_chats_impl.presentation.telegram.TelegramNewPersonHost
import io.paritytech.polkadotapp.tools_authentication_api.domain.BiometricEnrollmentChangedException
import androidx.core.view.isInvisible
import androidx.core.view.children
import androidx.core.view.WindowCompat
import io.paritytech.polkadotapp.feature_chats_impl.presentation.groups.compose.GroupJoinHost
import io.paritytech.polkadotapp.feature_chats_impl.presentation.drop.SecretDropHost
import io.paritytech.polkadotapp.app.root.presentation.root.compose.SayLoLockOverlay
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import android.view.WindowManager
import io.paritytech.polkadotapp.design.utils.AppCover
import io.paritytech.polkadotapp.design.utils.CaptureProtection
import io.paritytech.polkadotapp.tools_authentication_api.domain.BiometricsService
import io.paritytech.polkadotapp.common.domain.privacy.SayLoSessionMode
import io.paritytech.polkadotapp.common.domain.privacy.SayLoPrivacy
import android.content.Intent
import android.content.res.Resources
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.annotation.StyleRes
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.core.app.NotificationManagerCompat
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsAnimationCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import androidx.navigation.fragment.NavHostFragment
import dagger.hilt.android.AndroidEntryPoint
import io.paritytech.polkadotapp.app.BuildConfig
import io.paritytech.polkadotapp.app.R
import io.paritytech.polkadotapp.app.root.navigation.NavigationHolder
import io.paritytech.polkadotapp.app.root.presentation.root.compose.DevResetOverlay
import io.paritytech.polkadotapp.app.root.presentation.root.compose.RootNavBarHost
import io.paritytech.polkadotapp.app.root.presentation.root.compose.chatoverlay.ChatExtensionOverlayHost
import io.paritytech.polkadotapp.common.presentation.deeplink.DeeplinkProcessingOutcome
import io.paritytech.polkadotapp.common.presentation.formatters.time.LocalTimeFormatter
import io.paritytech.polkadotapp.common.presentation.formatters.time.TimeFormatter
import io.paritytech.polkadotapp.common.presentation.notification.AppNotificationHost
import io.paritytech.polkadotapp.common.presentation.notification.AppNotifier
import io.paritytech.polkadotapp.common.presentation.notification.error
import io.paritytech.polkadotapp.common.presentation.paymentAsset.LocalPaymentAssetBrand
import io.paritytech.polkadotapp.common.presentation.paymentAsset.PaymentAssetBrandProvider
import io.paritytech.polkadotapp.common.presentation.resources.ContextManager
import io.paritytech.polkadotapp.common.presentation.screens.ObserveViewModelEvents
import io.paritytech.polkadotapp.common.utils.observe
import io.paritytech.polkadotapp.common.utils.observeWhenCreated
import io.paritytech.polkadotapp.design.theme.PolkadotTheme
import io.paritytech.polkadotapp.designsystem.themes.PolkadotAppTheme
import io.paritytech.polkadotapp.feature_chats_impl.share.MediaShareReader
import io.paritytech.polkadotapp.feature_connection_status_api.presentation.ChainHealthBar
import io.paritytech.polkadotapp.feature_connection_status_api.presentation.ChainHealthBarDefaults
import javax.inject.Inject
import kotlin.math.roundToInt
import io.paritytech.polkadotapp.common.R as RCommon

@AndroidEntryPoint
class RootActivity : AppCompatActivity(R.layout.activity_root) {
    @Inject
    lateinit var navigationHolder: NavigationHolder

    @Inject
    lateinit var sayLoPrivacy: SayLoPrivacy

    @Inject
    lateinit var biometricsService: BiometricsService

    @Inject
    lateinit var contextManager: ContextManager

    @Inject
    lateinit var timeFormatter: TimeFormatter

    @Inject
    lateinit var appNotifier: AppNotifier

    @Inject
    lateinit var paymentAssetBrandProvider: PaymentAssetBrandProvider

    @Inject
    lateinit var mediaShareReader: MediaShareReader

    private val viewModel by viewModels<RootViewModel>()

    private val navHostFragment: NavHostFragment by lazy(LazyThreadSafetyMode.NONE) {
        supportFragmentManager.findFragmentById(R.id.rootNavHost) as NavHostFragment
    }

    private var lockOverlay: View? = null

    private val navController: NavController by lazy(LazyThreadSafetyMode.NONE) {
        navHostFragment.navController
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )
        intent?.dropNavigationExtras()

        super.onCreate(savedInstanceState)

        // SayLo: block screenshots, screen recording and the recents thumbnail on every screen.
        // Build with -Psaylo.allowScreenshots=true to turn this off while testing.
        if (!BuildConfig.ALLOW_SCREENSHOTS) {
            sayLoPrivacy.settings.observeWhenCreated { settings ->
                CaptureProtection.alwaysOn = settings.screenShield
                if (settings.screenShield) {
                    window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                } else {
                    window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                }
            }
        }

        navigationHolder.attach(navController)
        contextManager.attachActivity(this)

        // Splash takes itself off the back stack, so a restored process never runs it again to report that it passed.
        if (savedInstanceState != null && navController.currentDestination?.id != R.id.splashFragment) {
            viewModel.onRestoredPastSplash()
        }

        intent?.let { processIntent(it, isRestored = savedInstanceState != null) }

        handleDeeplinkOutcome()
        syncSplashScreenTheme()
        if (BuildConfig.DEBUG) {
            setupDevResetOverlay()
        }
        setupRootNavBar()
        setupAppNotificationOverlay()

        setupChatExtensionOverlay()
        setupChainHealthBar()
        setupSecretDropHost()
        setupGroupJoinHost()
        if (FeatureOption.TELEGRAM_CHATS.isEnabled) setupTelegramNewPersonHost()
        setupLockOverlay()
        followLockMode()
    }

    private fun followLockMode() {
        sayLoPrivacy.mode.observeWhenCreated { mode ->
            AppCover.isCovered = mode == SayLoSessionMode.LOCKED
            coverScreens(mode == SayLoSessionMode.LOCKED)
            if (mode == SayLoSessionMode.DECOY) showNothingOpenedBefore()
        }
    }

    // Under the panic PIN neither the screens left open nor the messages in the notification shade may stay.
    private fun showNothingOpenedBefore() {
        NotificationManagerCompat.from(this).cancelAll()
        navController.popBackStack(R.id.mainFragment, false)
    }

    override fun onStart() {
        super.onStart()
        sayLoPrivacy.onAppForegrounded()
        coverScreens(sayLoPrivacy.mode.value == SayLoSessionMode.LOCKED)
    }

    // Not only drawn over: what is behind the lock must not reach the screen reader or a keyboard either.
    private fun coverScreens(isLocked: Boolean) {
        findViewById<ViewGroup>(android.R.id.content).children
            .filter { it !== lockOverlay }
            .forEach { it.isInvisible = isLocked }
        if (isLocked) WindowCompat.getInsetsController(window, window.decorView).hide(WindowInsetsCompat.Type.ime())
    }

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) sayLoPrivacy.onAppBackgrounded()
    }

    private fun setupSecretDropHost() {
        val composeView = ComposeView(this).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                PolkadotTheme { SecretDropHost() }
            }
        }
        addContentView(composeView, ViewGroup.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
    }

    private fun setupGroupJoinHost() {
        val composeView = ComposeView(this).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                PolkadotTheme { GroupJoinHost() }
            }
        }
        addContentView(composeView, ViewGroup.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
    }

    private fun setupTelegramNewPersonHost() {
        val composeView = ComposeView(this).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                PolkadotTheme { TelegramNewPersonHost() }
            }
        }
        addContentView(composeView, ViewGroup.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
    }

    private fun setupLockOverlay() {
        lockOverlay = ComposeView(this).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                val mode by sayLoPrivacy.mode.collectAsStateWithLifecycle()
                val settings by sayLoPrivacy.settings.collectAsStateWithLifecycle()
                val scope = rememberCoroutineScope()
                PolkadotTheme {
                    SayLoLockOverlay(
                        locked = mode == SayLoSessionMode.LOCKED,
                        biometricAvailable = settings.biometricUnlock,
                        onPinEntered = sayLoPrivacy::unlockWithPin,
                        onBiometricClick = {
                            scope.launch {
                                biometricsService.performBiometricOnlyAuthentication()
                                    .onSuccess { sayLoPrivacy.unlockWithBiometrics() }
                                    .onFailure { if (it is BiometricEnrollmentChangedException) sayLoPrivacy.setBiometricUnlock(false) }
                            }
                        },
                    )
                }
            }
        }
        addContentView(lockOverlay, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
    }

    override fun onNewIntent(intent: Intent) {
        intent.dropNavigationExtras()
        super.onNewIntent(intent)

        processIntent(intent, isRestored = false)
    }

    override fun onDestroy() {
        super.onDestroy()

        contextManager.detachActivity()
        navigationHolder.detach()
    }

    private fun syncSplashScreenTheme() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return

        viewModel.appTheme.observeWhenCreated { theme ->
            splashScreen.setSplashScreenTheme(theme.splashScreenTheme)
        }
    }

    private fun handleDeeplinkOutcome() {
        viewModel.showDeeplinkOutcome.observe { deeplinkProcessingOutcome ->
            when (deeplinkProcessingOutcome) {
                DeeplinkProcessingOutcome.NoOp -> {}

                is DeeplinkProcessingOutcome.ShowMessage -> appNotifier.error(
                    deeplinkProcessingOutcome.message
                )

                is DeeplinkProcessingOutcome.Navigate -> deeplinkProcessingOutcome.navigate()
            }
        }
    }

    private fun setupDevResetOverlay() {
        val composeView = ComposeView(this).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                val showPrompt by viewModel.showDevResetPrompt.collectAsStateWithLifecycle()
                DevResetOverlay(
                    isVisible = showPrompt,
                    onStartOverClick = viewModel::onDevResetStartOverClick,
                    onDismissClick = viewModel::onDevResetDismissClick,
                )
            }
        }
        addContentView(composeView, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
    }

    private fun setupAppNotificationOverlay() {
        val composeView = ComposeView(this).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                val paymentAssetBrand by paymentAssetBrandProvider.brand.collectAsStateWithLifecycle()

                CompositionLocalProvider(LocalPaymentAssetBrand provides paymentAssetBrand) {
                    PolkadotTheme {
                        ObserveViewModelEvents(viewModel, appNotifier)

                        AppNotificationHost(modifier = Modifier.fillMaxSize(), notifier = appNotifier)
                    }
                }
            }
        }
        addContentView(composeView, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
    }

    private fun setupChainHealthBar() {
        findViewById<ComposeView>(R.id.connectionStatusBanner).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                val model by viewModel.chainsHealth.collectAsStateWithLifecycle()
                val tooltipVisible by viewModel.isNetworkStatusTooltipVisible.collectAsStateWithLifecycle()
                PolkadotTheme {
                    ChainHealthBar(
                        model = model,
                        tooltipVisible = tooltipVisible,
                        onTooltipDismiss = viewModel::dismissNetworkStatusTooltip,
                    )
                }
            }
        }

        val navHost = findViewById<View>(R.id.rootNavHost)
        val barHeightPx = (ChainHealthBarDefaults.ContentHeight.value * resources.displayMetrics.density).roundToInt()

        // Keyboard animation frames reach the subtree through this callback and never through the apply
        // listener below, so both have to inflate or the content jumps while the IME slides in.
        ViewCompat.setWindowInsetsAnimationCallback(
            navHost,
            object : WindowInsetsAnimationCompat.Callback(DISPATCH_MODE_CONTINUE_ON_SUBTREE) {
                override fun onProgress(
                    insets: WindowInsetsCompat,
                    runningAnimations: MutableList<WindowInsetsAnimationCompat>,
                ): WindowInsetsCompat = insets.inflateTopInsets(barHeightPx)
            },
        )

        ViewCompat.setOnApplyWindowInsetsListener(navHost) { _, insets ->
            insets.inflateTopInsets(barHeightPx)
        }
    }

    // Only the status-bar top: systemBars picks this up via its union, while setting the compound type
    // here would clobber navigationBars.top and push the chat input row upward.
    private fun WindowInsetsCompat.inflateTopInsets(extraTopPx: Int): WindowInsetsCompat {
        val statusBars = getInsets(WindowInsetsCompat.Type.statusBars())
        return WindowInsetsCompat.Builder(this)
            .setInsets(
                WindowInsetsCompat.Type.statusBars(),
                Insets.of(statusBars.left, statusBars.top + extraTopPx, statusBars.right, statusBars.bottom),
            )
            .build()
    }

    private fun setupRootNavBar() {
        val navHost = findViewById<View>(R.id.rootNavHost)
        val composeView = ComposeView(this).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                val chainsHealth by viewModel.chainsHealth.collectAsStateWithLifecycle()
                PolkadotTheme {
                    RootNavBarHost(navController = navController, chainsHealth = chainsHealth, backdropSource = navHost)
                }
            }
        }
        addContentView(composeView, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
    }

    private fun setupChatExtensionOverlay() {
        val composeView = ComposeView(this).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                CompositionLocalProvider(LocalTimeFormatter provides timeFormatter) {
                    ChatExtensionOverlayHost(
                        navController = navController,
                        overlays = viewModel.chatOverlays,
                        isOnboarded = viewModel.isOnboarded,
                        bottomNavHeight = viewModel.bottomNavHeight,
                    )
                }
            }
        }
        addContentView(composeView, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
    }

    private fun processIntent(intent: Intent, isRestored: Boolean) {
        if (mediaShareReader.canRead(intent)) {
            val isReplayed = isRestored || (intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) != 0
            if (!isReplayed) viewModel.handleMediaShare(mediaShareReader.read(intent))
            return
        }

        intent.data?.let {
            viewModel.handleDeepLink(it)
        }
    }
}

// The navigation library obeys these from any app, and would open screens that ask for a PIN or are only for debug builds.
private fun Intent.dropNavigationExtras() {
    runCatching { extras?.keySet().orEmpty().filter { it.startsWith("android-support-nav") }.forEach(::removeExtra) }
        .onFailure { replaceExtras(null as Bundle?) }
}

@get:StyleRes
private val PolkadotAppTheme.splashScreenTheme: Int
    get() = when (this) {
        PolkadotAppTheme.BerlinNight -> Resources.ID_NULL
        PolkadotAppTheme.BerlinDay -> RCommon.style.Theme_PolkadotApp_Splash_BerlinDay
        PolkadotAppTheme.Lisbon -> RCommon.style.Theme_PolkadotApp_Splash_Lisbon
        PolkadotAppTheme.Malta -> RCommon.style.Theme_PolkadotApp_Splash_Malta
        PolkadotAppTheme.Tokyo -> RCommon.style.Theme_PolkadotApp_Splash_Tokyo
    }
