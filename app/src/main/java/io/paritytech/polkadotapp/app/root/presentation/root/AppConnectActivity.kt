package io.paritytech.polkadotapp.app.root.presentation.root

import android.content.Intent
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dagger.hilt.android.AndroidEntryPoint
import io.paritytech.polkadotapp.app.BuildConfig
import io.paritytech.polkadotapp.app.root.presentation.root.compose.SayLoLockOverlay
import io.paritytech.polkadotapp.common.domain.privacy.SayLoPrivacy
import io.paritytech.polkadotapp.common.domain.privacy.SayLoSessionMode
import io.paritytech.polkadotapp.common.presentation.resources.ContextManager
import io.paritytech.polkadotapp.common.utils.observe
import io.paritytech.polkadotapp.common.utils.observeWhenCreated
import io.paritytech.polkadotapp.design.theme.PolkadotTheme
import io.paritytech.polkadotapp.feature_app_connect_impl.domain.ConnectRequest
import io.paritytech.polkadotapp.feature_app_connect_impl.presentation.AppConnectContract
import io.paritytech.polkadotapp.feature_app_connect_impl.presentation.AppConnectOutcome
import io.paritytech.polkadotapp.feature_app_connect_impl.presentation.AppConnectScreen
import io.paritytech.polkadotapp.feature_app_connect_impl.presentation.AppConnectViewModel
import io.paritytech.polkadotapp.tools_authentication_api.domain.BiometricEnrollmentChangedException
import io.paritytech.polkadotapp.tools_authentication_api.domain.BiometricsService
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Opened by another app that wants to know who the user is. Nothing leaves before the user taps Allow. */
@AndroidEntryPoint
class AppConnectActivity : AppCompatActivity() {
    @Inject
    lateinit var sayLoPrivacy: SayLoPrivacy

    @Inject
    lateinit var biometricsService: BiometricsService

    @Inject
    lateinit var contextManager: ContextManager

    private val viewModel by viewModels<AppConnectViewModel>()

    private var previousActivity: ComponentActivity? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)

        // Another app must not draw over the question or guide the tap on Allow.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) window.setHideOverlayWindows(true)
        window.decorView.filterTouchesWhenObscured = true

        if (!BuildConfig.ALLOW_SCREENSHOTS) {
            sayLoPrivacy.settings.observeWhenCreated { settings ->
                if (settings.screenShield) {
                    window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                } else {
                    window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                }
            }
        }

        // Set by Android to the app that gets the answer. Anything inside the intent could be made up.
        val permissions = runCatching { intent.getStringArrayExtra(AppConnectContract.EXTRA_PERMISSIONS) }.getOrNull().orEmpty()
        viewModel.onCaller(callingPackage, permissions.filterNotNull())
        viewModel.outcome.observe { outcome ->
            when (outcome) {
                is AppConnectOutcome.Allowed -> finishWith(outcome)
                AppConnectOutcome.Failed -> finishWith(AppConnectContract.ERROR_DENIED)
            }
        }

        setContent {
            PolkadotTheme {
                val request by viewModel.request.collectAsStateWithLifecycle()
                val mode by sayLoPrivacy.mode.collectAsStateWithLifecycle()
                val settings by sayLoPrivacy.settings.collectAsStateWithLifecycle()
                val scope = rememberCoroutineScope()

                AppConnectScreen(request = request, onAllow = viewModel::onAllowClick, onDeny = ::refuse)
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
                    onBack = ::refuse,
                )
            }
        }
    }

    override fun onStart() {
        super.onStart()
        // The fingerprint prompt opens on the attached activity; the main one attaches only once, so it gets its place back.
        previousActivity = contextManager.getActivity()
        contextManager.attachActivity(this)
        sayLoPrivacy.onAppForegrounded()
    }

    override fun onStop() {
        super.onStop()
        if (contextManager.getActivity() === this) {
            previousActivity?.takeUnless { it.isDestroyed }?.let(contextManager::attachActivity) ?: contextManager.detachActivity()
        }
        previousActivity = null
        if (!isChangingConfigurations) sayLoPrivacy.onAppBackgrounded()
    }

    private fun refuse() {
        val error = if (viewModel.request.value == ConnectRequest.NoAccount) AppConnectContract.ERROR_NO_ACCOUNT else AppConnectContract.ERROR_DENIED
        finishWith(error)
    }

    private fun finishWith(allowed: AppConnectOutcome.Allowed) {
        val result = Intent()
            .putExtra(AppConnectContract.RESULT_VERSION, AppConnectContract.VERSION)
            .putExtra(AppConnectContract.RESULT_USERNAME, allowed.identity.username)
            .putExtra(AppConnectContract.RESULT_ACCOUNT_ID, allowed.identity.accountId.value)
            .putExtra(AppConnectContract.RESULT_PERMISSIONS, allowed.permissions.map { it.key }.toTypedArray())
        setResult(RESULT_OK, result)
        finish()
    }

    private fun finishWith(error: String) {
        setResult(RESULT_CANCELED, Intent().putExtra(AppConnectContract.RESULT_ERROR, error))
        finish()
    }
}
