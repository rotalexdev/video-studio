package com.rotalex.videostudio.core.engine.render

import java.net.JarURLConnection
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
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

    /**
     * SHA-256 over every bundled card source (relative path + bytes,
     * sorted), or null when no sources are on the classpath. This is
     * the card-code factor of the strict-engine Phase 1 resume key:
     * computed from the classpath truth, never from an extracted
     * directory that a previous run may have written.
     */
    fun contentHash(): String? {
        val loader = CardSources::class.java.classLoader
        val entries = mutableListOf<Pair<String, ByteArray>>()
        for (url in loader.getResources(ROOT).toList()) {
            when (url.protocol) {
                "file" -> collectFromDirectory(Path.of(url.toURI()), entries)
                "jar" -> collectFromJar(url.toString(), entries)
            }
        }
        return if (entries.isEmpty()) {
            null
        } else {
            val digest = MessageDigest.getInstance("SHA-256")
            for ((relative, bytes) in entries.sortedBy { it.first }) {
                digest.update(relative.toByteArray(Charsets.UTF_8))
                digest.update(0)
                digest.update(bytes)
            }
            digest.digest().joinToString("") { "%02x".format(it) }
        }
    }

    private fun collectFromDirectory(
        sourceRoot: Path,
        entries: MutableList<Pair<String, ByteArray>>,
    ) {
        if (!Files.isDirectory(sourceRoot)) return
        Files.walk(sourceRoot).use { stream ->
            stream
                .filter { Files.isRegularFile(it) && it.fileName.toString().endsWith(".kt") }
                .forEach { source ->
                    entries += sourceRoot.relativize(source).toString() to Files.readAllBytes(source)
                }
        }
    }

    private fun collectFromJar(
        jarUrl: String,
        entries: MutableList<Pair<String, ByteArray>>,
    ) {
        val connection = JarConnectionFactory.connect(jarUrl)
        val jarPath = Path.of(connection.jarFileURL.toURI())
        JarFile(jarPath.toFile()).use { jar ->
            val jarEntries = jar.entries()
            while (jarEntries.hasMoreElements()) {
                val entry = jarEntries.nextElement()
                val name = entry.name
                if (!name.startsWith("$ROOT/") || !name.endsWith(".kt")) continue
                val bytes = jar.getInputStream(entry).use { it.readBytes() }
                entries += name.removePrefix("$ROOT/") to bytes
            }
        }
    }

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
        val connection = JarConnectionFactory.connect(jarUrl)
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
