plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "dev.galeria.app"
    compileSdk { version = release(37) { minorApiLevel = 2 } }
    defaultConfig {
        applicationId = "dev.galeria.app"
        minSdk = 26
        targetSdk = 36
        versionCode = 9
        versionName = "0.6.0"
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    // Un APK por arquitectura: FFmpeg pesa bastante en cada una.
    splits.abi {
        isEnable = true
        reset()
        include("arm64-v8a", "armeabi-v7a", "x86_64")
        isUniversalApk = false
    }
}

dependencies {
    implementation(project(":core:settings"))
    implementation(project(":core:designsystem"))
    implementation(project(":media:library"))
    implementation(project(":media:image"))
    implementation(project(":media:video"))
    implementation(project(":feature:gallery"))
    implementation(project(":feature:player"))
    implementation(project(":feature:viewer"))
    implementation(project(":feature:files"))
    implementation(project(":feature:settings"))
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.material3)
    implementation(libs.activity.compose)
    implementation(libs.core.ktx)
    implementation(libs.lifecycle.runtime.compose)
    implementation(libs.navigation.compose)
    implementation(libs.coil.compose)
    implementation(libs.coil.gif)
    implementation(libs.coil.video)
}
