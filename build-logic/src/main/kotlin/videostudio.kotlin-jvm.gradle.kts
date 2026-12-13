plugins {
    id("org.jetbrains.kotlin.jvm")
}

kotlin {
    jvmToolchain(21)
}

dependencies {
    // The repo-wide JUnit 5 test stack; modules add their own
    // test dependencies on top of these. Coordinates are literal
    // because precompiled script plugins get no generated catalog
    // accessors in this Gradle version (verified in CI: both a
    // settings-declared libs catalog and the default
    // gradle/libs.versions.toml stay unresolved inside precompiled
    // scripts). Mirror versions from ../gradle/libs.versions.toml.
    testImplementation(kotlin("test"))
    testImplementation("org.junit.jupiter:junit-jupiter:5.11.4")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher:1.11.4")
}

tasks.test {
    useJUnitPlatform()
}
