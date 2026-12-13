plugins {
    id("videostudio.kmp")
    id("videostudio.kotlin-serialization")
    alias(rootLibs.plugins.android.kotlin.multiplatform.library)
    alias(rootLibs.plugins.compose)
    alias(rootLibs.plugins.compose.compiler)
    id("videostudio.lint")
    id("videostudio.coverage")
}

kotlin {
    jvm()
    wasmJs {
        browser()
    }
    js {
        browser()
    }
    android {
        namespace = "com.rotalex.videostudio.shared"
        compileSdk = 37
        minSdk = 26
        compilerOptions {
            jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_21)
        }
        withHostTest {}
    }

    sourceSets {
        commonMain {
            dependencies {
                implementation(projects.core.domain)
                implementation(projects.render.cards)
                implementation(libs.ktor.client.core)
                implementation(libs.kotlinx.coroutines.core)
                implementation(rootLibs.kotlinx.serialization.json)
                implementation(rootLibs.jetbrains.compose.ui)
                implementation(rootLibs.jetbrains.compose.foundation)
                implementation(rootLibs.jetbrains.compose.material3)
            }
        }
        jvmMain {
            dependencies {
                implementation(libs.ktor.client.cio)
            }
        }
        androidMain {
            dependencies {
                implementation(libs.ktor.client.cio)
            }
        }
        commonTest {
            dependencies {
                implementation(kotlin("test"))
                implementation(libs.ktor.client.mock)
                implementation(libs.kotlinx.coroutines.test)
            }
        }
        jvmTest {
            dependencies {
                implementation(libs.junit.jupiter)
                runtimeOnly(libs.junit.platform.launcher)
            }
        }
    }
}

tasks.named<org.gradle.api.tasks.testing.Test>("jvmTest") {
    useJUnitPlatform()
}

// Browser test execution is out of scope here; common tests run
// on the JVM target and the Android host tests.
tasks.matching { it.name.contains("BrowserTest") }.configureEach {
    enabled = false
}

// Browser test compilations OOM the CI runners and are never
// executed (common tests run on JVM + Android host tests).
tasks.matching { it.name.contains("TestDevelopmentExecutableKotlin") && (it.name.endsWith("Js") || it.name.endsWith("WasmJs")) }
    .configureEach { enabled = false }

// Soft coverage floor from measured CI coverage (49.1% LINE after the adaptive-shell delegation
// in docs/lint-coverage.md), minus a 2-point margin.
kover {
    reports {
        verify {
            rule {
                bound {
                    minValue = 47
                }
            }
        }
    }
}
