plugins {
    alias(libs.plugins.android.library)
}

android { namespace = "dev.galeria.media.image" }

dependencies {
    api(project(":core:model"))
    implementation(project(":media:library"))
    implementation(libs.exifinterface)
    implementation(libs.coroutines.android)
}
