plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
    alias(libs.plugins.room)
}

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

    testOptions {
        unitTests.isIncludeAndroidResources = true
        // Robolectric's Android 16 runtime reads JDK internals.
        unitTests.all { it.jvmArgs("--add-exports=java.base/jdk.internal.access=ALL-UNNAMED") }
    }

    // Migration tests (Robolectric) read the exported schemas as assets.
    sourceSets {
        getByName("test") {
            assets.directories += "$projectDir/schemas"
        }
    }
}

// Exported schemas are committed: every version's JSON is what migration tests start from (CLAUDE.md rule 8).
room {
    schemaDirectory("$projectDir/schemas")
}

dependencies {
    lintChecks(project(":lint-checks"))
    api(project(":core:model"))
    implementation(project(":core:domain"))
    api(project(":core:network"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.room.runtime)
    ksp(libs.room.compiler)
    implementation(libs.datastore)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.hilt.android)
    implementation(libs.tink.android)
    // Argon2id for backup passwords (BackupCrypto), as Forkcast.
    implementation(libs.bouncycastle.prov)
    ksp(libs.hilt.compiler)
    api(libs.androidx.work.runtime)
    implementation(libs.hilt.work)
    ksp(libs.hilt.androidx.compiler)
    implementation(project(":core:importer"))
    // Text recognition for scanned cookbook pages, on the phone (IMP-8), as Forkcast's label scan.
    implementation(libs.mlkit.text)
    implementation(libs.kotlinx.coroutines.play.services)
    // A PDF page's pictures and where they sit (Phase 8.11): Android's PdfRenderer gives neither. Its BouncyCastle
    // (jdk15to18) would clash with ours (jdk18on), and only public-key encrypted PDFs need it.
    implementation(libs.pdfbox.android) { exclude(group = "org.bouncycastle") }

    testImplementation(libs.junit4)
    testImplementation(libs.truth)
    testImplementation(libs.turbine)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.androidx.test.ext.junit)
    testImplementation(libs.room.testing)
    testImplementation(libs.ktor.client.mock)
    testImplementation(libs.androidx.work.testing)
}
