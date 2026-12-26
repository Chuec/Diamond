import org.jetbrains.compose.desktop.application.dsl.TargetFormat

plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.compose.desktop)
}

kotlin { jvmToolchain(21) }

dependencies {
    implementation(project(":core:model"))
    implementation(libs.desktop.windows)
    implementation(libs.desktop.material3)
    implementation(libs.serialization.json)
    implementation(libs.coroutines.swing)
    implementation(libs.jna)
    implementation(libs.jna.platform)
    testImplementation(libs.junit)
    testImplementation(libs.desktop.uitest)
}

// Sistema de diseño común con la app del móvil: mismo código y misma tipografía.
kotlin.sourceSets["main"].kotlin.srcDir(rootDir.resolve("core/designsystem/src/shared/kotlin"))
tasks.processResources { from(rootDir.resolve("core/designsystem/src/main/res/font/inter.ttf")) }

// libmpv-2.dll y ffmpeg.exe no son código del proyecto: ver README.
val natives = layout.projectDirectory.dir("appResources")
tasks.test {
    maxParallelForks = 2 // el motor y la interfaz se prueban a la vez
    systemProperty("compose.application.resources.dir", natives.dir("windows-x64").asFile.path)
    systemProperty("capturas", layout.buildDirectory.dir("capturas").get().asFile.path)
}

compose.desktop.application {
    mainClass = "dev.galeria.desktop.MainKt"
    jvmArgs("-Xmx2g", "--enable-native-access=ALL-UNNAMED")
    nativeDistributions {
        targetFormats(TargetFormat.Msi)
        appResourcesRootDir.set(natives)
        packageName = "Diamond"
        packageVersion = "1.0.0"
        modules("java.instrument", "jdk.localedata", "jdk.unsupported", "jdk.management")
        windows { iconFile.set(project.file("icono.ico")); menu = true; shortcut = true; perUserInstall = true; upgradeUuid = "6f0c0d5e-3f0b-4c55-9d0e-6d1f7a3f2b10" }
    }
}
