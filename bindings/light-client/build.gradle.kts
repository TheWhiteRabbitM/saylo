plugins {
    id("polkadotapp.android.rust")
}

android {
    namespace = "io.paritytech.polkadotapp.lightclient"

    sourceSets.getByName("main").java.srcDir("src/main/generated")
}

cargo {
    libname = "light_client_java"
    targets = listOf("arm64")
}

dependencies {
    implementation(libs.hilt.android)
    ksp(libs.hilt.android.compiler)

    implementation(project(":common"))
    implementation(project(":chains"))

    implementation(libs.neovisionaries.websocket)
    implementation(variantOf(libs.jna) { artifactType("aar") })

    testImplementation(project(":test-shared"))
    testImplementation(libs.mockk)
    testImplementation(libs.kotlinx.coroutines.test)
}
