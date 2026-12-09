plugins {
    alias(rootLibs.plugins.kotlin.multiplatform)
    alias(rootLibs.plugins.compose)
    alias(rootLibs.plugins.compose.compiler)
}

kotlin {
    js {
        browser {
            binaries.executable()
        }
    }
    wasmJs {
        browser {
            binaries.executable()
        }
    }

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
                // CanvasBasedWindow lives in web-core; the Ktor Js
                // engine ships inside ktor-client-core for js/wasm.
                implementation(libs.jetbrains.compose.web.core)
            }
        }
    }
}

// Browser test execution is out of scope for this unit (compile
// and link proof only); there are no browser test sources.
tasks.matching { it.name.contains("BrowserTest") }.configureEach {
    enabled = false
}
