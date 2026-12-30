package io.paritytech.polkadotapp.tools_authentication_impl.data.methods

import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import io.paritytech.polkadotapp.common.presentation.navigation.OverlayCoordinator
import io.paritytech.polkadotapp.common.presentation.resources.ContextManager
import io.paritytech.polkadotapp.common.utils.CoroutineDispatchers
import io.paritytech.polkadotapp.common.utils.flatMap
import io.paritytech.polkadotapp.common.utils.flatten
import io.paritytech.polkadotapp.common.utils.runCancellableCatching
import io.paritytech.polkadotapp.tools_authentication_api.domain.AuthenticationCancelledException
import io.paritytech.polkadotapp.tools_authentication_api.domain.AuthenticationFailedException
import io.paritytech.polkadotapp.tools_authentication_api.domain.DeviceLockStatus
import io.paritytech.polkadotapp.tools_authentication_impl.data.AuthenticationMethod
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import javax.inject.Inject
import kotlin.coroutines.resume
import io.paritytech.polkadotapp.common.R as RCommon

class BiometricPromptAuthenticationMethod @Inject constructor(
    private val contextManager: ContextManager,
    private val deviceLockStatus: DeviceLockStatus,
    private val coroutineDispatchers: CoroutineDispatchers,
    private val overlayCoordinator: OverlayCoordinator,
    private val enrollmentKey: BiometricEnrollmentKey,
) : AuthenticationMethod {
    companion object {
        private const val ALLOWED_BIOMETRICS = BIOMETRIC_WEAK or DEVICE_CREDENTIAL
    }

    override suspend fun authenticateUser(): Result<Unit> = authenticateOnActivity(::authenticateUseInternal)

    override suspend fun authenticateWithBiometricOnly(): Result<Unit> = authenticateOnActivity(::authenticateWithBiometricOnlyInternal)

    override fun trustEnrolledBiometrics() = enrollmentKey.forget()

    private suspend fun authenticateOnActivity(authenticate: suspend (FragmentActivity) -> Result<Unit>): Result<Unit> {
        val activity = contextManager.getActivity() as? FragmentActivity
            ?: return Result.failure(AuthenticationFailedException("No activity attached to show the prompt"))

        return overlayCoordinator.forbidOverlays().use {
            runCancellableCatching { authenticate(activity) }.flatten()
        }
    }

    private suspend fun authenticateUseInternal(activity: FragmentActivity): Result<Unit> {
        val biometricManager = BiometricManager.from(activity)

        val context = contextManager.applicationContext

        return biometricManager.prepareForAuthentication().flatMap {
            val promptInfo = BiometricPrompt.PromptInfo.Builder()
                .setTitle(context.getString(RCommon.string.authentication_title))
                .setDescription(context.getString(RCommon.string.authentication_description))
                .setAllowedAuthenticators(ALLOWED_BIOMETRICS)
                .build()

            promptInfo.authenticate(activity)
        }
    }

    private suspend fun authenticateWithBiometricOnlyInternal(activity: FragmentActivity): Result<Unit> {
        if (BiometricManager.from(activity).canAuthenticate(BIOMETRIC_STRONG) != BiometricManager.BIOMETRIC_SUCCESS) {
            return Result.failure(AuthenticationFailedException("No strong biometric is ready"))
        }

        val context = contextManager.applicationContext
        val promptInfo = BiometricPrompt.PromptInfo.Builder()
            .setTitle(context.getString(RCommon.string.authentication_title))
            .setDescription(context.getString(RCommon.string.authentication_description))
            .setNegativeButtonText(context.getString(RCommon.string.common_cancel))
            .setAllowedAuthenticators(BIOMETRIC_STRONG)
            .build()

        return enrollmentKey.cipher().flatMap { cipher -> promptInfo.authenticate(activity, BiometricPrompt.CryptoObject(cipher)) }
    }

    private suspend fun BiometricPrompt.PromptInfo.authenticate(
        activity: FragmentActivity,
        proof: BiometricPrompt.CryptoObject? = null,
    ): Result<Unit> {
        return withContext(coroutineDispatchers.main) {
            suspendCancellableCoroutine { continuation ->
                if (activity.supportFragmentManager.isStateSaved) {
                    val exception = AuthenticationCancelledException("BiometricPrompt drops a request made after onSaveInstanceState")
                    continuation.resume(Result.failure(exception))
                    return@suspendCancellableCoroutine
                }

                val biometricPrompt = BiometricPrompt(
                    activity, ContextCompat.getMainExecutor(activity),
                    object : BiometricPrompt.AuthenticationCallback() {
                        override fun onAuthenticationError(
                            errorCode: Int,
                            errString: CharSequence,
                        ) {
                            continuation.resume(Result.failure(biometricPromptError(errorCode, errString)))
                        }

                        override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                            continuation.resume(runCatching { result.useProof(proof) })
                        }
                    })

                continuation.invokeOnCancellation {
                    biometricPrompt.cancelAuthentication()
                }

                if (proof == null) biometricPrompt.authenticate(this@authenticate) else biometricPrompt.authenticate(this@authenticate, proof)
            }
        }
    }

    // The cipher refuses to work unless a biometric of the time of the key was really used.
    private fun BiometricPrompt.AuthenticationResult.useProof(proof: BiometricPrompt.CryptoObject?) {
        if (proof != null) checkNotNull(cryptoObject?.cipher) { "The prompt gave no proof back" }.doFinal(ByteArray(1))
    }

    private suspend fun BiometricManager.prepareForAuthentication(): Result<Unit> {
        return when (canAuthenticate(ALLOWED_BIOMETRICS)) {
            BiometricManager.BIOMETRIC_SUCCESS -> Result.success(Unit)

            BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE ->
                Result.failure(AuthenticationFailedException("No matching hardware found to perform authentication"))

            BiometricManager.BIOMETRIC_ERROR_HW_UNAVAILABLE ->
                Result.failure(AuthenticationFailedException("Hardware to perform authentication is currently unavailable. Try again later."))

            BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED -> {
                BiometricExecutor(contextManager, deviceLockStatus, coroutineDispatchers).execute()
            }

            else -> Result.failure(AuthenticationFailedException("Unknown authentication hardware state"))
        }
    }
}
