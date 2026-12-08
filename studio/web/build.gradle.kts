plugins {
    alias(rootLibs.plugins.kotlin.multiplatform)
    alias(rootLibs.plugins.kotlin.serialization)
}

kotlin {
    js {
        browser()
        nodejs {
            // Use the system Node.js: settings repositories are
            // FAIL_ON_PROJECT_REPOS, which forbids the Node
            // distribution repository the plugin would add.
            download = false
        }
        binaries.executable()
    }

    sourceSets {
        val jsMain by getting {
            dependencies {
                implementation(rootLibs.kotlinx.html)
                implementation(rootLibs.kotlinx.serialization.json)
                implementation(libs.kotlinx.coroutines.core)
            }
        }
    }
}
