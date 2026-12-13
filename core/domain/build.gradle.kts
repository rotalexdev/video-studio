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
    }
}

// Soft coverage floor from measured CI coverage (0.0% LINE
// in docs/lint-coverage.md), minus a 2-point margin.
kover {
    reports {
        verify {
            rule {
                bound {
                    minValue = 0
                }
            }
        }
    }
}
