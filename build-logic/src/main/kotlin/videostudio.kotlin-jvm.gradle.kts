plugins {
    id("org.jetbrains.kotlin.jvm")
}

kotlin {
    jvmToolchain(21)
}

// Precompiled script plugins do not see generated catalog accessors
// (libs.* does not resolve here), so read the shared local catalog
// through the API instead of duplicating coordinates/versions.
val junitVersion = extensions
    .getByType(org.gradle.api.initialization.resolve.VersionCatalogsExtension::class.java)
    .named("libs")
    .findVersion("junit-jupiter")
    .get()
    .requiredVersion

dependencies {
    // The repo-wide JUnit 5 test stack; modules add their own
    // test dependencies on top of these.
    testImplementation(kotlin("test"))
    testImplementation("org.junit.jupiter:junit-jupiter:$junitVersion")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher:$junitVersion")
}

tasks.test {
    useJUnitPlatform()
}
