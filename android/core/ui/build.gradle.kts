plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.compose.compiler)
    alias(libs.plugins.ksp)
}

android {
    namespace = "net.theluckycoder.familyphotos.core.ui"
    compileSdk {
        version = release(37) { minorApiLevel = 1 }
    }

    defaultConfig {
        minSdk = 30
    }

    buildFeatures.compose = true
}

dependencies {
    implementation(project(":core:data"))

    // Kotlin
    implementation(libs.kotlin.coroutinesAndroid)
    implementation(libs.kotlin.dateTime)

    // AndroidX
    implementation(libs.androidx.core)
    implementation(libs.androidx.window)

    // Compose
    val composeBom = platform(libs.compose.bom)
    implementation(composeBom)
    implementation(libs.compose.ui)
    implementation(libs.compose.toolingPreview)
    debugImplementation(libs.compose.tooling)
    implementation(libs.compose.foundation)
    implementation(libs.compose.material3)
    implementation(libs.compose.animation)
    implementation(libs.compose.activity)

    // Navigation
    implementation(libs.androidx.navigation3.ui)

    // Paging
    implementation(libs.paging.compose)

    // Hilt
    implementation(libs.dagger.android)
    ksp(libs.kotlin.metadataJvm)
    ksp(libs.dagger.compiler)

    // Coil
    implementation(libs.coil.core)
}
