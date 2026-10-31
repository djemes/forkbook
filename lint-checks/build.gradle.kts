import org.jetbrains.kotlin.gradle.dsl.KotlinVersion

// Forkbook's own lint checks, run by `lintDebug` in :app and :core:data.
plugins {
    alias(libs.plugins.kotlin.jvm)
}

kotlin {
    compilerOptions {
        // Lint loads checks with its own bundled Kotlin; keep the jar readable by it.
        apiVersion.set(KotlinVersion.KOTLIN_2_2)
        languageVersion.set(KotlinVersion.KOTLIN_2_2)
    }
}

dependencies {
    compileOnly(libs.lint.api)
    compileOnly(libs.lint.checks)

    testImplementation(libs.lint.api)
    testImplementation(libs.lint.checks)
    testImplementation(libs.lint.tests)
    testImplementation(libs.junit4)
}
