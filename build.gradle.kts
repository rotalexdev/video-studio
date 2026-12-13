plugins {
    alias(rootLibs.plugins.kotlin.jvm) apply false
    alias(rootLibs.plugins.kotlin.multiplatform) apply false
    alias(rootLibs.plugins.kotlin.serialization) apply false
    // AGP must be declared at the root so its jar shares the
    // classpath with the Kotlin plugin; otherwise applying
    // com.android.application fails generating KotlinAndroidTarget
    // against the removed BaseVariant API (AGP 9 classloader issue).
    alias(rootLibs.plugins.android.application) apply false
    alias(rootLibs.plugins.android.kotlin.multiplatform.library) apply false
}

// The Wasm yarn-lock store task intermittently fails validation
// on Windows (its input yarn.lock is produced by a racing npm
// install); it only caches the lock between runs, so disable it.
tasks.matching { it.name == "kotlinWasmStoreYarnLock" || it.name == "kotlinStoreYarnLock" }.configureEach {
    enabled = false
}

// Skiko 0.148.2 is the first release exporting
// Paragraph__1nGetUnresolvedCodepointsCount for JS/Wasm, which
// the Compose 1.11.1 Kotlin API already calls; 0.144.6 (bundled
// by Compose 1.11.1) crashes composed text at runtime on web.
// Plain constraints lose against Compose's strictly pinned
// 0.150.0 (whose JS/Wasm glue dropped that export again, proven
// by the web e2e LinkError), so force the aligned version set.
allprojects {
    configurations.configureEach {
        resolutionStrategy {
            force(
                "org.jetbrains.skiko:skiko:0.148.2",
                "org.jetbrains.skiko:skiko-js:0.148.2",
                "org.jetbrains.skiko:skiko-wasm-js:0.148.2",
                "org.jetbrains.skiko:skiko-js-wasm-runtime:0.148.2",
            )
        }
    }
}

