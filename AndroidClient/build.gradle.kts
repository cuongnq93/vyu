// Versions are in gradle/libs.versions.toml: Gradle 9.4.1, AGP 9.2.1, Kotlin 2.3.21, JDK 17.
plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    alias(libs.plugins.kotlin.compose) apply false
}
