package com.rotalex.videostudio.cli

import java.nio.file.Files
import java.nio.file.Path

sealed interface StudioBuildResult {
    data class Success(val assetsDir: Path) : StudioBuildResult

    data object MissingWrapper : StudioBuildResult

    data class BuildFailed(val exitCode: Int) : StudioBuildResult

    data object MissingDistribution : StudioBuildResult
}

/**
 * Builds the `:studio:web` distribution through the workspace Gradle
 * wrapper (§10.1 `studio build`). The Gradle invocation is injected
 * so the result handling stays unit-testable without running a
 * build.
 */
object StudioBuild {
    const val GRADLE_TASK = ":studio:web:build"

    fun wrapper(root: Path, windows: Boolean = isWindows()): Path? {
        val name = if (windows) "gradlew.bat" else "gradlew"
        val candidate = root.resolve(name)
        return if (Files.isRegularFile(candidate)) candidate else null
    }

    fun command(wrapper: Path, windows: Boolean = isWindows()): List<String> =
        if (windows) {
            listOf("cmd", "/c", wrapper.toString(), GRADLE_TASK)
        } else {
            listOf(wrapper.toString(), GRADLE_TASK)
        }

    fun run(root: Path, execute: (List<String>, Path) -> Int): StudioBuildResult {
        val wrapper = wrapper(root) ?: return StudioBuildResult.MissingWrapper
        val exit = execute(command(wrapper), root)
        if (exit != 0) return StudioBuildResult.BuildFailed(exit)
        return findAssets(root)
            ?.let { StudioBuildResult.Success(it) }
            ?: StudioBuildResult.MissingDistribution
    }

    /**
     * Locates the built shell (`index.html`) under the web
     * distribution directory; null when nothing was built.
     */
    fun findAssets(root: Path): Path? {
        val dist = root.resolve("studio/web/build/dist")
        if (!Files.isDirectory(dist)) return null
        return Files.walk(dist).use { stream ->
            stream
                .filter { Files.isRegularFile(it) && it.fileName.toString() == "index.html" }
                .findFirst()
                .orElse(null)
                ?.parent
        }
    }

    private fun isWindows(): Boolean =
        System.getProperty("os.name").lowercase().contains("windows")
}
