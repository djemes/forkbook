plugins {
    alias(libs.plugins.kotlin.jvm)
}

// Pure JVM: page parsing and draft assembly are tested with no Android SDK.
dependencies {
    api(project(":core:model"))
    implementation(project(":core:domain"))
    implementation(libs.jsoup)
    implementation(libs.kotlinx.serialization.json)

    testImplementation(libs.junit4)
    testImplementation(libs.truth)
}
