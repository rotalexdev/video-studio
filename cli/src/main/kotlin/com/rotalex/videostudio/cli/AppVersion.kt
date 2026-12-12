package com.rotalex.videostudio.cli

/**
 * The single application version source: the `appVersion` Gradle
 * property in the root `gradle.properties` (settable with
 * `-PappVersion=<v>`, fed from the release tag in CI) expanded into
 * the `version.txt` classpath resource at build time. Outside a
 * Gradle-built artifact there is no version to report, so the
 * fallback is `unknown` rather than a second, drifting literal.
 */
object AppVersion {
    val VERSION: String = AppVersion::class.java
        .getResourceAsStream("/version.txt")
        ?.bufferedReader()
        ?.use { it.readText().trim() }
        ?.takeIf { it.isNotBlank() }
        ?: "unknown"
}
