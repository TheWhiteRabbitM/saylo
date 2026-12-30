plugins {
    id("polkadotapp.android.library")
    id("polkadotapp.android.compose")
}

android {
    namespace = "io.paritytech.polkadotapp.feature_settings_api"
}

dependencies {
    api(project(":common"))

    implementation(project(":design"))
}