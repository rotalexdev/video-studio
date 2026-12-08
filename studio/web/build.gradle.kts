plugins {
    // Legacy apply without version: the root build already puts the
    // Kotlin plugins on the classpath (jvm + serialization apply
    // false); requesting multiplatform with a version conflicts with
    // the already-loaded kotlin-gradle-plugin.
    id("org.jetbrains.kotlin.multiplatform")
    id("org.jetbrains.kotlin.plugin.serialization")
}

kotlin {
    js(BROWSER) {
        browser()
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
