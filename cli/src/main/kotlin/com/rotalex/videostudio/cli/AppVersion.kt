package com.rotalex.videostudio.cli

/**
 * The single application version source: the `appVersion` Gradle
 * property (settable with `-PappVersion=<v>`, fed from the release
 * tag in CI) expanded into the `version.txt` classpath resource at
 * build time. Falls back to the snapshot default outside Gradle.
 */
object AppVersion {
    val VERSION: String = AppVersion::class.java
        .getResourceAsStream("/version.txt")
        ?.bufferedReader()
        ?.use { it.readText().trim() }
        ?.takeIf { it.isNotBlank() }
        ?: "0.1.0-SNAPSHOT"
}
