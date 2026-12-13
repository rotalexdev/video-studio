plugins {
    id("videostudio.kmp")
    alias(rootLibs.plugins.compose)
    alias(rootLibs.plugins.compose.compiler)
    alias(rootLibs.plugins.android.kotlin.multiplatform.library)
    id("videostudio.lint")
    id("videostudio.coverage")
}

kotlin {
    jvm {
        compilerOptions {
            jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_21)
        }
    }
    android {
        namespace = "com.rotalex.videostudio.render.cards"
        compileSdk = 37
        minSdk = 26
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
                implementation(projects.core.domain)
                implementation(rootLibs.jetbrains.compose.ui)
                implementation(rootLibs.jetbrains.compose.foundation)
                implementation(rootLibs.jetbrains.compose.material3)
                implementation(rootLibs.jetbrains.compose.ui.tooling.preview)
            }
        }
        jvmTest {
            dependencies {
                implementation(kotlin("test"))
                implementation(libs.junit.jupiter)
                implementation(projects.core.engine)
                implementation(rootLibs.jetbrains.compose.ui.tooling.preview)
                runtimeOnly(libs.junit.platform.launcher)
            }
        }
    }
}

// Bundle the card .kt sources as resources so the render service can
// hand them to the fast-compose binary via --source-root at runtime
// (the binary renders generated chunk sources from source, §7.3).
val copyCardSources by tasks.registering(Copy::class) {
    from("src/commonMain/kotlin")
    include("**/*.kt")
    into(layout.buildDirectory.dir("generated/render-card-sources/render-cards-sources"))
}

tasks.named<org.gradle.language.jvm.tasks.ProcessResources>("jvmProcessResources") {
    dependsOn(copyCardSources)
    from(layout.buildDirectory.dir("generated/render-card-sources"))
}

tasks.named<org.gradle.api.tasks.testing.Test>("jvmTest") {
    useJUnitPlatform()
    testLogging {
        events("passed", "skipped", "failed")
        exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
    }
}

// Soft coverage floor from measured CI coverage (6.3% LINE
// in docs/lint-coverage.md), minus a 2-point margin.
kover {
    reports {
        verify {
            rule {
                bound {
                    minValue = 4
                }
            }
        }
    }
}
