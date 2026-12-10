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
        val commonMain by getting
        val wasmJsMain by getting
        wasmJsMain.dependencies {
            implementation(npm("@js-joda/core", "3.2.0"))
        }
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

// Serialize the heavy production compiles: two concurrent
// production JS compilations OOM-ed a CI runner. The wasm
// compile additionally waits for this project's js compile.
tasks.matching { it.name.contains("ProductionExecutable") }.configureEach {
    mustRunAfter(":studio:web:compileProductionExecutableKotlinJs")
    if (name.contains("Wasm")) {
        mustRunAfter(":webApp:compileProductionExecutableKotlinJs")
    }
}

// Compose Wasm pulls @js-joda/core transitively; on Windows the
// Wasm webpack cannot resolve it unless the version is pinned
// through yarn resolutions at the root npm project.
rootProject.plugins.withType(
    org.jetbrains.kotlin.gradle.targets.js.yarn.YarnPlugin::class.java,
) {
    rootProject.the<org.jetbrains.kotlin.gradle.targets.js.yarn.YarnRootExtension>()
        .resolution("@js-joda/core", "3.2.0")
}
