// A JVM client for end-to-end checks against a real Vyu host (tools/e2e.sh).
plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
    application
}

kotlin { jvmToolchain(17) }

dependencies {
    implementation(project(":protocol"))
}

application {
    mainClass.set("io.github.cuongnq93.vyu.cli.MainKt")
    applicationName = "vyu-cli"
}
