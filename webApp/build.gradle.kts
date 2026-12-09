plugins {
    alias(rootLibs.plugins.kotlin.multiplatform)
    alias(rootLibs.plugins.compose)
    alias(rootLibs.plugins.compose.compiler)
}

kotlin {
    // Compile/link proof only in this unit (like wasmJs below):
    // two production JS executables in one build OOM the CI
    // runners. Executable packaging follows with the
    // distribution switch.
    js {
        browser()
    }
    // Compile/link proof only in this unit (like the spike): the
    // executable browser packaging follows with the distribution
    // switch, after the Windows yarn-lock store task is tamed.
    wasmJs()

    sourceSets {
        commonMain {
            dependencies {
                implementation(projects.shared)
                implementation(projects.core.domain)
                implementation(rootLibs.jetbrains.compose.ui)
                implementation(rootLibs.jetbrains.compose.foundation)
                implementation(rootLibs.jetbrains.compose.material3)
            }
        }
        jsMain {
            dependencies {
                // The Ktor Js engine ships inside ktor-client-core
                // for the js/wasmJs targets.
                implementation(libs.ktor.client.core)
            }
        }
        wasmJsMain {
            dependencies {
                implementation(libs.ktor.client.core)
            }
        }
    }
}

// Browser test execution is out of scope for this unit (compile
// and link proof only); there are no browser test sources.
tasks.matching { it.name.contains("BrowserTest") }.configureEach {
    enabled = false
}
