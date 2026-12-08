package com.rotalex.videostudio.core.engine.render

import java.net.JarURLConnection
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.util.jar.JarFile

/**
 * Extracts the bundled `:render:cards` Kotlin sources (packaged as
 * the `render-cards-sources` classpath resources) into a directory
 * the fast-compose binary can use via `--source-root`, so generated
 * chunk/poster sources resolve `com.rotalex.videostudio.render.*`
 * declarations from source (§7.3 render-from-source).
 *
 * Returns true when at least one source was extracted.
 */
internal object CardSources {

    private const val ROOT = "render-cards-sources"

    fun extractTo(targetDir: Path): Boolean {
        val loader = CardSources::class.java.classLoader
        val urls = loader.getResources(ROOT).toList()
        if (urls.isEmpty()) return false
        var extracted = false
        for (url in urls) {
            extracted = when (url.protocol) {
                "file" -> extractFromDirectory(Path.of(url.toURI()), targetDir)
                "jar" -> extractFromJar(url.toString(), targetDir)
                else -> false
            } || extracted
        }
        return extracted
    }

    private fun extractFromDirectory(sourceRoot: Path, targetDir: Path): Boolean {
        if (!Files.isDirectory(sourceRoot)) return false
        var found = false
        Files.walk(sourceRoot).use { stream ->
            stream
                .filter { Files.isRegularFile(it) && it.fileName.toString().endsWith(".kt") }
                .forEach { source ->
                    val relative = sourceRoot.relativize(source)
                    val target = targetDir.resolve(relative.toString())
                    Files.createDirectories(target.parent)
                    Files.copy(source, target, StandardCopyOption.REPLACE_EXISTING)
                    found = true
                }
        }
        return found
    }

    private fun extractFromJar(jarUrl: String, targetDir: Path): Boolean {
        val connection = JarURLConnection(JarConnectionFactory.connect(jarUrl))
        val jarPath = Path.of(connection.jarFileURL.toURI())
        var found = false
        JarFile(jarPath.toFile()).use { jar ->
            val entries = jar.entries()
            while (entries.hasMoreElements()) {
                val entry = entries.nextElement()
                val name = entry.name
                if (!name.startsWith("$ROOT/") || !name.endsWith(".kt")) continue
                val relative = name.removePrefix("$ROOT/")
                val target = targetDir.resolve(relative)
                Files.createDirectories(target.parent)
                jar.getInputStream(entry).use { input ->
                    Files.copy(input, target, StandardCopyOption.REPLACE_EXISTING)
                }
                found = true
            }
        }
        return found
    }

    // Small indirection so the JarURLConnection type stays explicit.
    private object JarConnectionFactory {
        fun connect(spec: String): java.net.JarURLConnection =
            java.net.URL(spec).openConnection() as java.net.JarURLConnection
    }
}
