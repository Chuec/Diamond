pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}
rootProject.name = "GaleriaUniversal"
include(
    ":app",
    ":core:model", ":core:settings", ":core:designsystem",
    ":media:library", ":media:player", ":media:image", ":media:video",
    ":desktop",
    ":feature:gallery", ":feature:player", ":feature:viewer", ":feature:files", ":feature:settings",
)
