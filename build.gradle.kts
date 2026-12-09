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
tasks.matching { it.name == "kotlinWasmStoreYarnLock" }.configureEach {
    enabled = false
}
