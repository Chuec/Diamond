plugins {
    alias(libs.plugins.android.library)
}

android { namespace = "dev.galeria.media.library" }

dependencies {
    implementation(project(":core:model"))
    implementation(libs.coroutines.android)
    api(libs.coil.compose)
}
