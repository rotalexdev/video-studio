plugins {
    alias(rootLibs.plugins.kotlin.multiplatform)
    alias(rootLibs.plugins.kotlin.serialization)
}

kotlin {
    js {
        // Library binaries: `build` compile-verifies the shell
        // without the webpack/Node.js setup, which conflicts with
        // the settings repositories mode. The executable
        // distribution (webpack) lands with the `studio build`
        // packaging unit.
        binaries.library()
    }

    sourceSets {
        val jsMain by getting {
            dependencies {
                implementation(rootLibs.kotlinx.html)
                implementation(rootLibs.kotlinx.serialization.json)
                implementation(libs.kotlinx.coroutines.core)
                implementation(libs.kotlinx.browser)
            }
        }
    }
}
