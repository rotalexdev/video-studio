plugins {
    alias(rootLibs.plugins.kotlin.jvm)
    alias(rootLibs.plugins.compose)
    alias(rootLibs.plugins.compose.compiler)
}

kotlin {
    jvmToolchain(21)
}

dependencies {
    implementation(projects.shared)
    implementation(projects.core.domain)
    implementation(projects.core.engine)
    implementation(projects.render.cards)
    implementation(rootLibs.jetbrains.compose.ui)
    implementation(rootLibs.jetbrains.compose.foundation)
    implementation(rootLibs.jetbrains.compose.material3)
    implementation(rootLibs.kotlinx.coroutines.core)

    testImplementation(kotlin("test"))
    testImplementation(libs.junit.jupiter)
    // Skiko natives for headless ImageComposeScene capture
    // (paired with Compose Multiplatform 1.11.1 from the catalog).
    testRuntimeOnly("org.jetbrains.skiko:skiko-awt-runtime-linux-x64:0.148.2")
    testRuntimeOnly("org.jetbrains.skiko:skiko-awt-runtime-windows-x64:0.148.2")
    testRuntimeOnly("org.jetbrains.skiko:skiko-awt-runtime-linux-arm64:0.148.2")
    testRuntimeOnly(libs.junit.platform.launcher)
}

tasks.test {
    useJUnitPlatform()
    testLogging {
        events("passed", "skipped", "failed")
        exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
    }
}
