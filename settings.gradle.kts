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
rootProject.name = "Locanion"
include(
    ":app",
    ":core:geo",
    ":core:database",
    ":core:mock-engine",
    ":core:ui",
    ":feature:map",
    ":feature:favorites",
    ":feature:routes",
    ":feature:joystick",
    ":feature:diagnostics",
)
