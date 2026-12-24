plugins {
    alias(libs.plugins.android.library)
}

android {
    namespace = "io.locanion.feature.joystick"
    compileSdk { version = release(37) { minorApiLevel = 2 } }
    defaultConfig { minSdk = 26 }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    implementation(project(":core:mock-engine"))
    implementation(libs.androidx.core.ktx)
    implementation(libs.coroutines.android)
}
