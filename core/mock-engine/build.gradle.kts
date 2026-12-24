plugins {
    alias(libs.plugins.android.library)
}

android {
    namespace = "io.locanion.core.engine"
    compileSdk { version = release(37) { minorApiLevel = 2 } }
    defaultConfig { minSdk = 26 }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    api(project(":core:geo"))
    api(project(":core:database"))
    implementation(libs.androidx.core.ktx)
    testImplementation(libs.junit)
}
