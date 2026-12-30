package io.paritytech.polkadotapp.tools_authentication_impl.data

interface AuthenticationMethod {
    suspend fun authenticateUser(): Result<Unit>

    /** A strong biometric only, without the phone's PIN as a way around it. */
    suspend fun authenticateWithBiometricOnly(): Result<Unit>

    fun trustEnrolledBiometrics()
}
