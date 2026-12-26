plugins {
    alias(libs.plugins.android.library)
}

android { namespace = "dev.galeria.core.settings" }

dependencies {
    api(project(":core:model"))
    implementation(libs.datastore)
    implementation(libs.serialization.json)
}
