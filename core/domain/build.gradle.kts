plugins {
    id("videostudio.kmp")
    id("videostudio.kotlin-serialization")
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
