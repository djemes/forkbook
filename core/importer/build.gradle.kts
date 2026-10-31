plugins {
    alias(libs.plugins.kotlin.jvm)
}

// Pure JVM: page parsing and draft assembly are tested in cloud sessions with no Android SDK.
dependencies {
    api(project(":core:model"))
    implementation(project(":core:domain"))

    testImplementation(libs.junit4)
    testImplementation(libs.truth)
}
