// A JVM client for end-to-end checks against a real Sill host (tools/e2e.sh).
plugins {
    id("org.jetbrains.kotlin.jvm")
    id("org.jetbrains.kotlin.plugin.serialization")
    application
}

kotlin { jvmToolchain(17) }

dependencies {
    implementation(project(":protocol"))
}

application {
    mainClass.set("app.sill.cli.MainKt")
    applicationName = "sill-cli"
}
