package io.paritytech.polkadotapp.tools_authentication_api.domain

/** The fingerprints or faces on the phone are not the ones that were there when unlocking with them was turned on. */
class BiometricEnrollmentChangedException : Exception("The biometrics enrolled on the phone have changed")
