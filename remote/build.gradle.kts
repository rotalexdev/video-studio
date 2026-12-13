plugins {
    id("videostudio.kmp")
    id("videostudio.kotlin-serialization")
    id("videostudio.lint")
    id("videostudio.coverage")
}

kotlin {
    jvm()
    wasmJs {
        browser()
    }

    sourceSets {
        commonMain {
            dependencies {
                implementation(libs.kotlinx.coroutines.core)
                implementation(rootLibs.kotlinx.serialization.core)
                implementation(rootLibs.kotlinx.serialization.json)
            }
        }
        commonTest {
            dependencies {
                implementation(kotlin("test"))
            }
        }
        jvmTest {
            dependencies {
                implementation(libs.junit.jupiter)
                implementation(libs.mockk)
                implementation(libs.turbine)
                implementation(libs.kotlinx.coroutines.test)
                runtimeOnly(libs.junit.platform.launcher)
            }
        }
    }
}

tasks.named<org.gradle.api.tasks.testing.Test>("jvmTest") {
    useJUnitPlatform()
}

// Browser test compilations are never executed in this module.
tasks.matching { it.name.contains("BrowserTest") }.configureEach {
    enabled = false
}

// Soft coverage floor from measured CI coverage (67.8% LINE
// in docs/lint-coverage.md), minus a 2-point margin.
kover {
    reports {
        verify {
            rule {
                bound {
                    minValue = 65
                }
            }
        }
    }
}
