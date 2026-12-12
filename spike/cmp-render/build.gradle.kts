plugins {
    alias(rootLibs.plugins.kotlin.multiplatform)
    alias(rootLibs.plugins.compose)
    alias(rootLibs.plugins.compose.compiler)
}

kotlin {
    jvm()
    // Compile/link proof for the Wasm target; no browser execution
    // in this spike (the js target is the known-good baseline).
    wasmJs()

    sourceSets {
        commonMain {
            dependencies {
                implementation(libs.fastcompose)
                implementation(rootLibs.jetbrains.compose.ui)
                implementation(rootLibs.jetbrains.compose.foundation)
                implementation(rootLibs.jetbrains.compose.material3)
            }
        }
        jvmTest {
            dependencies {
                implementation(kotlin("test"))
                implementation(libs.junit.jupiter)
                implementation(projects.core.domain)
                implementation(projects.core.engine)
                implementation(rootLibs.jetbrains.compose.ui.tooling.preview)
                // Skiko natives for ImageComposeScene (paired with
                // Compose 1.11.1, which fast-compose 0.3.0 resolves to).
                runtimeOnly("org.jetbrains.skiko:skiko-awt-runtime-linux-x64:0.148.2")
                runtimeOnly("org.jetbrains.skiko:skiko-awt-runtime-windows-x64:0.148.2")
                runtimeOnly("org.jetbrains.skiko:skiko-awt-runtime-linux-arm64:0.148.2")
                runtimeOnly(libs.junit.platform.launcher)
            }
        }
    }
}

tasks.named<org.gradle.api.tasks.testing.Test>("jvmTest") {
    useJUnitPlatform()
    testLogging {
        events("passed", "skipped", "failed")
        exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
    }
}
