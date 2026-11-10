import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
    alias(libs.plugins.baselineprofile)
    alias(libs.plugins.roborazzi)
    alias(libs.plugins.aboutlibraries.android)
}

// ---- Version: versionCode = commit count, so PC builds and CI releases share one rising counter.
// CI checks out full history (fetch-depth: 0).
val gitCommitCount: Int = providers.exec {
    commandLine("git", "rev-list", "--count", "HEAD")
    isIgnoreExitValue = true
}.standardOutput.asText.get().trim().toIntOrNull() ?: 1

val gitDescribe: String = providers.exec {
    commandLine("git", "describe", "--tags", "--always", "--dirty")
    isIgnoreExitValue = true
}.standardOutput.asText.get().trim()

// Release workflow passes -PversionName=<tag without v>. Local builds: "0.1.0-3-gabc1234" style.
val appVersionName: String = providers.gradleProperty("versionName").orNull
    ?: when {
        gitDescribe.startsWith("v") -> gitDescribe.removePrefix("v")
        gitDescribe.isNotEmpty() -> "0.0.0-dev+$gitDescribe"
        else -> "0.0.0-dev"
    }

// ---- Signing. One key for every build that can reach the phone (debug from this PC and
// releases from CI), so updates always install over existing data. The key never enters
// the repo: locally it's read from the git-ignored keys/ folder, in CI from env secrets.
val localSigning = Properties().apply {
    val f = rootProject.file("keys/forkbook-release-credentials.txt")
    if (f.isFile) f.inputStream().use { load(it) }
}

fun signingValue(propKey: String, envKey: String): String? =
    localSigning.getProperty(propKey)?.takeIf { it.isNotBlank() } ?: System.getenv(envKey)?.takeIf { it.isNotBlank() }

// A stored path that no longer exists (the project folder moved) falls back to the same file name in keys/.
val releaseStoreFile: File? = signingValue("storeFile", "FORKBOOK_KEYSTORE_FILE")?.let { rootProject.file(it) }
    ?.let { f -> f.takeIf { it.isFile } ?: rootProject.file("keys/${f.name}").takeIf { it.isFile } }
val hasReleaseKey = releaseStoreFile != null

// ---- Distribution: `github` is the only channel that ships. `play` is prepared for a later
// Google Play build and its variants exist only with -Pforkbook.play, so every build, test and
// lint command stays one variant.
val playEnabled = providers.gradleProperty("forkbook.play").isPresent

android {
    // No hardcoded user-facing text: XML via HardcodedText, Kotlin via :lint-checks.
    lint {
        error += "HardcodedText"
        // Every shipped language complete and well-formed, and no strings left behind.
        error += listOf("MissingTranslation", "ExtraTranslation", "MissingQuantity", "ImpliedQuantity", "StringFormatMatches", "StringFormatInvalid", "StringFormatCount", "UnusedResources")
    }

    namespace = "app.forkbook"
    compileSdk = 37

    defaultConfig {
        applicationId = "app.forkbook"
        minSdk = 29
        targetSdk = 37
        versionCode = gitCommitCount
        versionName = appVersionName
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        // ML Kit's text recognition ships a native library per ABI (about 11 MB each). 32-bit x86 runs only on old
        // emulators, never a phone, so it's left out; x86_64 stays for today's emulators.
        ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a", "x86_64") }
    }

    flavorDimensions += "distribution"
    productFlavors {
        create("github") {
            dimension = "distribution"
            isDefault = true
            buildConfigField("String", "DISTRIBUTION", "\"github\"")
        }
        create("play") {
            dimension = "distribution"
            buildConfigField("String", "DISTRIBUTION", "\"play\"")
        }
    }

    signingConfigs {
        if (hasReleaseKey) {
            create("release") {
                storeFile = releaseStoreFile
                storePassword = signingValue("storePassword", "FORKBOOK_KEYSTORE_PASSWORD")
                keyAlias = signingValue("keyAlias", "FORKBOOK_KEY_ALIAS")
                keyPassword = signingValue("keyPassword", "FORKBOOK_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        debug {
            // en-XA (long, accented) and ar-XB (right-to-left) to check layouts.
            isPseudoLocalesEnabled = true
            // With the release key present (owner's PC), debug builds share its signature.
            // Without it (CI, other machines), the standard debug key is used.
            if (hasReleaseKey) signingConfig = signingConfigs.getByName("release")
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            if (hasReleaseKey) signingConfig = signingConfigs.getByName("release")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    testOptions {
        unitTests.isIncludeAndroidResources = true
        // Robolectric's Android 16 runtime reads JDK internals.
        // Robolectric keeps a sandbox per SDK and qualifiers; past ~1,150 tests the default 512 MB ran out, and 2 GB left CI short beside the build daemons (8.4).
        unitTests.all {
            it.jvmArgs("--add-exports=java.base/jdk.internal.access=ALL-UNNAMED")
            it.maxHeapSize = "1536m"
        }
    }

    packaging {
        resources.excludes += "/META-INF/{AL2.0,LGPL2.1}"
    }

    // Only the app's languages: library strings in 80 others would bloat resources.arsc and could
    // show a system dialog in a language the app doesn't speak.
    androidResources {
        localeFilters += listOf("en", "pt-rBR", "en-rXA", "ar-rXB")
    }
}

// Forkbook's own license, readable offline in About › Licenses (Phase 1): the repo-root files are
// the one source, copied into the assets at build time.
abstract class CopyAppLicense : DefaultTask() {
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.NAME_ONLY)
    abstract val licenseFiles: ConfigurableFileCollection

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @TaskAction
    fun copy() {
        val dir = outputDir.get().asFile.resolve("licenses")
        dir.deleteRecursively()
        dir.mkdirs()
        licenseFiles.forEach { it.copyTo(dir.resolve(it.name)) }
    }
}

val copyAppLicense = tasks.register<CopyAppLicense>("copyAppLicense") {
    licenseFiles.from(rootProject.file("LICENSE"), rootProject.file("LICENSE-ADDITIONAL-PERMISSION.md"))
}

androidComponents {
    beforeVariants { if (it.productFlavors.any { (_, flavor) -> flavor == "play" } && !playEnabled) it.enable = false }
    onVariants { it.sources.assets?.addGeneratedSourceDirectory(copyAppLicense, CopyAppLicense::outputDir) }
}

// The one shipped flavor keeps the flavor-less task names that CLAUDE.md and CI use
// (without these, `./gradlew testDebugUnitTest lintDebug` would quietly skip :app).
mapOf(
    "testDebugUnitTest" to "testGithubDebugUnitTest",
    "lintDebug" to "lintGithubDebug",
    "installDebug" to "installGithubDebug",
    "connectedDebugAndroidTest" to "connectedGithubDebugAndroidTest",
    "recordRoborazziDebug" to "recordRoborazziGithubDebug",
    "verifyRoborazziDebug" to "verifyRoborazziGithubDebug",
).forEach { (alias, task) -> tasks.register(alias) { dependsOn(task) } }

// Baseline Profile (NFR-3), as Forkcast: generated on the emulator on demand and committed, so release
// builds (CI included) use it without a device.
baselineProfile {
    automaticGenerationDuringBuild = false
    saveInSrc = true
    dexLayoutOptimization = true
}

dependencies {
    lintChecks(project(":lint-checks"))
    implementation(project(":core:model"))
    implementation(libs.androidx.profileinstaller)
    baselineProfile(project(":baselineprofile"))
    implementation(project(":core:domain"))
    implementation(project(":core:importer"))
    implementation(project(":core:data"))
    implementation(project(":core:network"))
    implementation(libs.kotlinx.serialization.json)

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.browser)
    implementation(libs.media3.exoplayer)
    implementation(libs.media3.ui)
    implementation(libs.androidx.core.splashscreen)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.navigation.compose)

    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.graphics)
    implementation(libs.compose.ui.tooling.preview)
    implementation(libs.compose.material3)
    implementation(libs.compose.material3.adaptive)
    implementation(libs.compose.material3.adaptive.layout)
    implementation(libs.compose.material3.adaptive.navigation)
    debugImplementation(libs.compose.ui.tooling)
    debugImplementation(libs.compose.ui.test.manifest)

    implementation(libs.androidx.work.runtime)
    implementation(libs.hilt.work)
    ksp(libs.hilt.androidx.compiler)
    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)
    implementation(libs.hilt.lifecycle.viewmodel.compose)

    implementation(libs.coil.compose)
    // Cookbook page photos (IMP-8): a live camera view, as Forkcast's photo screen.
    implementation(libs.camera.core)
    implementation(libs.camera.camera2)
    implementation(libs.camera.lifecycle)
    implementation(libs.camera.compose)
    implementation(libs.reorderable)
    implementation(libs.aboutlibraries.compose.m3)

    testImplementation(libs.junit4)
    testImplementation(libs.truth)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.androidx.test.ext.junit)
    testImplementation(platform(libs.compose.bom))
    testImplementation(libs.compose.ui.test.junit4)
    testImplementation(libs.roborazzi)
    testImplementation(libs.roborazzi.compose)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.turbine)
    testImplementation(libs.ktor.client.mock)
    testImplementation(libs.tink.android)
    // ViewModel tests run on a real in-memory database.
    testImplementation(libs.room.runtime)
    testImplementation(libs.datastore)
}
