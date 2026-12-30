plugins {
    id("polkadotapp.android.rust")
}

android {
    namespace = "io.paritytech.polkadotapp.tinyasr"
}

cargo {
    libname = "tinyasr_java"
}
