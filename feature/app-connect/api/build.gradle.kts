plugins {
    id("polkadotapp.android.library")
}

android {
    namespace = "io.paritytech.polkadotapp.feature_app_connect_api"
}

dependencies {
    api(project(":common"))
}
