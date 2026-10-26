// The Android app (docs/superpowers/specs/2026-10-25-android-client-design.md). A build made with
// -Psill.testHooks=true is "Sill check": another application ID, so it never touches an installed
// Sill, and the TEST ONLY launch extras of TestHooks.kt, which tools/device-check.sh drives. Every
// other build ignores those extras.
plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

val testHooks = providers.gradleProperty("sill.testHooks").orNull == "true"

android {
    namespace = "app.sill.android"
    compileSdk = 36
    buildToolsVersion = "36.0.0"

    defaultConfig {
        applicationId = "app.sill.android"
        minSdk = 29
        targetSdk = 36
        versionCode = 1
        versionName = "0.1.0"
        buildConfigField("boolean", "TEST_HOOKS", testHooks.toString())
        resValue("string", "app_name", if (testHooks) "Sill check" else "Sill")
        if (testHooks) applicationIdSuffix = ".check"
    }

    buildFeatures {
        compose = true
        buildConfig = true
        resValues = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildTypes {
        release {
            isMinifyEnabled = false
        }
    }
}

dependencies {
    implementation(project(":protocol"))
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.foundation)
    implementation(libs.compose.material3)
    implementation(libs.activity.compose)
    implementation(libs.lifecycle.runtime.compose)
    implementation(libs.core.ktx)
    implementation(libs.window)
    implementation(libs.kotlinx.coroutines.android)
    testImplementation(libs.junit)
}
