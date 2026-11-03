pluginManagement {
    repositories {
        google {
            content {
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("com\\.google.*")
                includeGroupByRegex("androidx.*")
            }
        }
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

rootProject.name = "forkbook"

// Pure Kotlin: these build and test without the Android SDK (planning/ARCHITECTURE.md §2).
include(":core:model")
include(":core:domain")
include(":core:importer")
include(":core:network")
// Lint checks of our own (hardcoded user-facing text).
include(":lint-checks")

// Android modules. -PjvmOnly leaves them out, so a machine with no SDK can run the modules above.
if (!providers.gradleProperty("jvmOnly").isPresent) {
    include(":app")
    include(":core:data")
    // Generates the Baseline Profile on the emulator (NFR-3); never part of a normal build.
    include(":baselineprofile")
}
