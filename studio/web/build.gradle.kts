plugins {
    alias(rootLibs.plugins.kotlin.multiplatform)
    alias(rootLibs.plugins.kotlin.serialization)
}

kotlin {
    js {
        browser {
            // Emit a single named bundle so the shell's index.html
            // can load it from /assets/studio.js.
            commonWebpackConfig {
                outputFileName = "studio.js"
            }
        }
        binaries.executable()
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
