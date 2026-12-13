plugins {
    id("org.jetbrains.kotlin.jvm")
}

kotlin {
    jvmToolchain(21)
}

dependencies {
    // The repo-wide JUnit 5 test stack; modules add their own
    // test dependencies on top of these. Versions come from
    // build-logic/gradle/libs.versions.toml, mirrored from the
    // root local catalog.
    testImplementation(kotlin("test"))
    testImplementation(libs.junit.jupiter)
    testRuntimeOnly(libs.junit.platform.launcher)
}

tasks.test {
    useJUnitPlatform()
}
