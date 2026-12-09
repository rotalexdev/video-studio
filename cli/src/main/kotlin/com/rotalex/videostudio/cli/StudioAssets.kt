package com.rotalex.videostudio.cli

import java.nio.file.Files
import java.nio.file.Path

/**
 * Locates a locally built webApp distribution under the workspace
 * (`studio/web/build/dist`), used by `serve` as the developer
 * precedence source ahead of the cache and the Release download.
 * There is no dedicated build command: developers build the
 * bundle from source with the `:studio:web:build` Gradle task.
 */
object StudioAssets {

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
}
