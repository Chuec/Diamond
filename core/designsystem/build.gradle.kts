plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "dev.galeria.core.designsystem"
    // «shared» lo compila también :desktop: solo admite código que exista en AndroidX y en Compose Desktop.
    sourceSets["main"].kotlin.directories += "src/shared/kotlin"
}

dependencies {
    implementation(project(":core:model"))
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.material3)
    implementation(libs.core.ktx)
}
