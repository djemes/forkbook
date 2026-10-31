plugins {
    alias(libs.plugins.android.library)
}

// Room, repositories, workers and SecretStore arrive from Phase 1 on.
android {
    // No hardcoded user-facing text: XML via HardcodedText, Kotlin via :lint-checks.
    lint {
        error += "HardcodedText"
    }

    namespace = "app.forkbook.core.data"
    compileSdk = 37

    defaultConfig {
        minSdk = 29
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    lintChecks(project(":lint-checks"))
    api(project(":core:model"))
    implementation(project(":core:domain"))
    api(project(":core:network"))
}
