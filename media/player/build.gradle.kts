plugins {
    alias(libs.plugins.android.library)
}

android { namespace = "dev.galeria.media.player" }

dependencies {
    implementation(project(":core:model"))
    api(libs.media3.exoplayer)
    implementation(libs.nextlib)
    implementation(libs.coroutines.android)
}
