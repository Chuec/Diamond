plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.compose)
}

android { namespace = "dev.galeria.feature.player" }

dependencies {
    implementation(project(":core:model"))
    implementation(project(":core:settings"))
    implementation(project(":core:designsystem"))
    implementation(project(":media:library"))
    implementation(project(":media:player"))
    implementation(project(":media:video"))
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.material3)
    implementation(libs.lifecycle.viewmodel.compose)
    implementation(libs.lifecycle.runtime.compose)
    implementation(libs.media3.ui)
    implementation(libs.activity.compose)
    implementation(libs.core.ktx)
}
