import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.dsl.KotlinJvmProjectExtension

plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.library) apply false
    alias(libs.plugins.android.test) apply false
    alias(libs.plugins.baselineprofile) apply false
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    alias(libs.plugins.ksp) apply false
    alias(libs.plugins.hilt) apply false
    alias(libs.plugins.room) apply false
    alias(libs.plugins.detekt) apply false
    alias(libs.plugins.aboutlibraries.android) apply false
    alias(libs.plugins.roborazzi) apply false
}

// When the project folder is inside OneDrive, build output goes outside it so OneDrive
// doesn't sync or lock thousands of generated files.
val externalBuildRoot: String? = providers.environmentVariable("LOCALAPPDATA").orNull
    ?.takeIf { rootDir.absolutePath.contains("OneDrive", ignoreCase = true) }

if (externalBuildRoot != null) {
    allprojects {
        val name = if (path == ":") "root" else path.removePrefix(":").replace(':', '/')
        layout.buildDirectory.set(file("$externalBuildRoot/forkbook-build/$name"))
    }
}

subprojects {
    plugins.withId("org.jetbrains.kotlin.jvm") {
        // CI runs `testDebugUnitTest`, which only Android modules have: without this alias the
        // pure-Kotlin modules' tests never run in CI.
        tasks.register("testDebugUnitTest") { dependsOn("test") }

        // A target rather than a toolchain, so any JDK 17 or newer builds these.
        extensions.configure<JavaPluginExtension> {
            sourceCompatibility = JavaVersion.VERSION_17
            targetCompatibility = JavaVersion.VERSION_17
        }
        extensions.configure<KotlinJvmProjectExtension> {
            compilerOptions.jvmTarget.set(JvmTarget.JVM_17)
        }
    }
}

// Static analysis: detekt on every Kotlin module, its default rules plus config/detekt/detekt.yml.
// No baseline: the code starts clean, and new findings are fixed, not recorded.
subprojects {
    apply(plugin = "dev.detekt")
    extensions.configure<dev.detekt.gradle.extensions.DetektExtension> {
        buildUponDefaultConfig.set(true)
        config.setFrom(rootProject.file("config/detekt/detekt.yml"))
        source.setFrom(fileTree("src") { include("**/kotlin/**/*.kt") })
        parallel.set(true)
    }
}
