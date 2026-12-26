plugins {
    alias(libs.plugins.android.library)
}

android { namespace = "dev.galeria.media.video" }

dependencies {
    api(project(":core:model"))
    implementation(project(":media:library"))
    implementation(libs.media3.transformer)
    implementation(libs.media3.effect)
    implementation(libs.coroutines.android)
}
