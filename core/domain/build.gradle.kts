plugins {
    id("videostudio.kmp")
    id("videostudio.kotlin-serialization")
    id("videostudio.lint")
    id("videostudio.coverage")
}

kotlin {
    jvm {
        compilerOptions {
            jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_21)
        }
    }
    wasmJs {
        browser()
    }
    js {
        browser()
    }

    sourceSets {
        commonMain {
            dependencies {
                implementation(rootLibs.kotlinx.serialization.core)
                implementation(rootLibs.kotlinx.serialization.json)
            }
        }
        jvmTest {
            dependencies {
                implementation(kotlin("test"))
                implementation(libs.junit.jupiter)
                runtimeOnly(libs.junit.platform.launcher)
            }
        }
    }
}

tasks.named<org.gradle.api.tasks.testing.Test>("jvmTest") {
    useJUnitPlatform()
}

// Browser test execution is out of scope here; the JVM tests above
// pin the common model behavior on the CI runners.
tasks.matching { it.name.contains("BrowserTest") }.configureEach {
    enabled = false
}

// Soft coverage floor from measured CI coverage (89.6% LINE
// in docs/lint-coverage.md), minus a 2-point margin.
kover {
    reports {
        verify {
            rule {
                bound {
                    minValue = 87
                }
            }
        }
    }
}
