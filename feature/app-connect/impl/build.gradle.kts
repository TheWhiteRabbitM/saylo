plugins {
    id("polkadotapp.android.library")
    id("polkadotapp.android.compose")
    id("polkadotapp.android.hilt")
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "io.paritytech.polkadotapp.feature_app_connect_impl"
}

dependencies {
    api(project(":feature:app-connect:api"))

    implementation(project(":common"))
    implementation(project(":design"))
    implementation(project(":chains"))

    implementation(project(":feature:account:api"))
    implementation(project(":feature:balances:api"))
    implementation(project(":feature:chats:api"))
    implementation(project(":feature:people:api"))
    implementation(project(":feature:pgas:api"))
    implementation(project(":feature:tokens:api"))
    implementation(project(":feature:usernames:api"))
    implementation(project(":feature:statement-store:api"))
    implementation(project(":feature:transaction-storage:api"))
    implementation(project(":feature:transactions:api"))

    testImplementation(project(":test-shared"))
    testImplementation(libs.mockk)
    testImplementation(libs.kotlinx.coroutines.test)
}
