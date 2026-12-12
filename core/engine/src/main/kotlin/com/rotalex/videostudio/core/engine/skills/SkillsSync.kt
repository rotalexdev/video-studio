package com.rotalex.videostudio.core.engine.skills

import com.rotalex.videostudio.core.domain.BundleReport
import com.rotalex.videostudio.core.domain.SkillDiff
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.PosixFilePermissions
import java.security.MessageDigest
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

/** Raised when a bundle cannot be built or verified. */
class BundleException(message: String) : Exception(message)

/**
 * Skill zip synchronization (legacy check_zips / restore_skills):
 * `download/<name>.zip` files are the authoritative copies of
 * `skills/<name>/`. Comparison is by sha256 over relative paths,
 * tolerating a single common root segment inside the zip.
 * Restore rewrites the skill dir from its zip idempotently.
 */
class SkillsSync {

    fun skillsDir(payloadRoot: Path): Path = payloadRoot.resolve("skills")

    fun downloadDir(payloadRoot: Path): Path = payloadRoot.resolve("download")

    /** Skill names that have both a zip and a skills directory, sorted. */
    fun pairedSkills(payloadRoot: Path): Pair<List<String>, List<String>> {
        val skills = skillsDir(payloadRoot)
        val download = downloadDir(payloadRoot)
        if (!Files.isDirectory(download)) return emptyList<String>() to emptyList()
        val paired = mutableListOf<String>()
        val skipped = mutableListOf<String>()
        for (zip in zipFiles(download)) {
            val name = zip.fileName.toString().removeSuffix(".zip")
            if (Files.isDirectory(skills.resolve(name))) paired += name else skipped += name
        }
        return paired.sorted() to skipped.sorted()
    }

    fun compare(name: String, zipPath: Path, skillDir: Path): SkillDiff {
        val zipTree = zipHashes(zipPath, skillDir.parent ?: skillDir)
        val dirTree = dirHashes(skillDir)
        val onlyInZip = (zipTree.keys - dirTree.keys).sorted()
        val onlyInDir = (dirTree.keys - zipTree.keys).sorted()
        val different = zipTree.keys.intersect(dirTree.keys)
            .filter { zipTree.getValue(it) != dirTree.getValue(it) }
            .sorted()
        val identical = zipTree.keys.intersect(dirTree.keys).size - different.size
        return SkillDiff(
            name = name,
            onlyInZip = onlyInZip,
            onlyInDir = onlyInDir,
            different = different,
            identical = identical,
        )
    }

    /**
     * Rewrites `skills/<name>/` from its zip: stale files removed,
     * zip contents written, script extensions made executable where
     * POSIX permissions exist. Returns the file count written.
     */
    fun restore(name: String, zipPath: Path, skillDir: Path): Int {
        val tree = zipTree(zipPath, skillDir.parent ?: skillDir)
        if (Files.isDirectory(skillDir)) {
            val stale = mutableListOf<Path>()
            Files.walk(skillDir).use { stream ->
                stream.filter { Files.isRegularFile(it) }.forEach { stale.add(it) }
            }
            for (file in stale) Files.delete(file)
        }
        Files.createDirectories(skillDir)
        for ((relative, bytes) in tree) {
            val target = skillDir.resolve(relative)
            target.parent?.let { Files.createDirectories(it) }
            Files.write(target, bytes)
            if (relative.substringAfterLast(".") in EXECUTABLE_SUFFIXES) {
                runCatching {
                    Files.setPosixFilePermissions(
                        target,
                        PosixFilePermissions.fromString("rwxr-xr-x"),
                    )
                }
            }
        }
        return tree.size
    }

    /**
     * Re-packages `skills/<name>/` into `download/<name>.zip` with
     * the `<name>/` prefix and the fixed 2026-01-01 timestamps,
     * preserving the previous entry order where possible.
     */
    fun buildZip(name: String, skillDir: Path, zipPath: Path): Int {
        require(Files.isDirectory(skillDir)) { "skills/$name/ does not exist" }
        val files = dirFiles(skillDir)
        val relatives = files.map { skillDir.relativize(it).toString().replace('\\', '/') }
        val oldOrder = if (Files.isRegularFile(zipPath)) {
            ZipFile(zipPath.toFile()).use { zip ->
                zip.entries().toList()
                    .map { it.name.removePrefix("$name/") }
                    .filter { it.isNotEmpty() }
            }
        } else {
            emptyList()
        }
        val orderedRelatives = oldOrder.filter { it in relatives } +
            relatives.filter { it !in oldOrder }.sorted()
        zipPath.parent?.let { Files.createDirectories(it) }
        ZipOutputStream(BufferedOutputStream(FileOutputStream(zipPath.toFile()))).use { zip ->
            zip.setLevel(6)
            for (relative in orderedRelatives) {
                val entry = ZipEntry("$name/$relative")
                entry.method = ZipEntry.DEFLATED
                entry.timeLocal = BUILD_TIMESTAMP
                zip.putNextEntry(entry)
                zip.write(Files.readAllBytes(skillDir.resolve(relative)))
                zip.closeEntry()
            }
        }
        return orderedRelatives.size
    }

    /**
     * Builds the todo-en-uno bundle zip: LEEME first (when present),
     * then the legacy roots in order with the legacy exclusions.
     * Returns entries, raw total bytes and per-section counts.
     */
    fun buildBundle(payloadRoot: Path, date: LocalDate = LocalDate.now()): BundleReport {
        val destination = downloadDir(payloadRoot)
            .resolve("colab-farm-todo-en-uno_$date.zip")
        val collected = mutableListOf<Path>()
        for (rootName in BUNDLE_ROOTS) {
            val root = payloadRoot.resolve(rootName)
            if (Files.isRegularFile(root)) {
                collected.add(root)
            } else if (Files.isDirectory(root)) {
                val found = mutableListOf<Path>()
                Files.walk(root).use { stream ->
                    stream
                        .filter { Files.isRegularFile(it) }
                        .forEach { found.add(it) }
                }
                found.sort()
                for (file in found) {
                    val relative = payloadRoot.relativize(file)
                    if (file != destination && includeInBundle(relative)) {
                        collected.add(file)
                    }
                }
            }
        }
        val totalBytes = collected.sumOf { Files.size(it) }
        destination.parent?.let { Files.createDirectories(it) }
        val leeme = downloadDir(payloadRoot).resolve("LEEME-colab-farm.md")
        ZipOutputStream(BufferedOutputStream(FileOutputStream(destination.toFile()))).use { zip ->
            zip.setLevel(6)
            if (Files.isRegularFile(leeme)) {
                val entry = ZipEntry("LEEME.md")
                entry.method = ZipEntry.DEFLATED
                zip.putNextEntry(entry)
                zip.write(Files.readAllBytes(leeme))
                zip.closeEntry()
            }
            for (file in collected) {
                val entry = ZipEntry(
                    payloadRoot.relativize(file).toString().replace('\\', '/'),
                )
                entry.method = ZipEntry.DEFLATED
                zip.putNextEntry(entry)
                zip.write(Files.readAllBytes(file))
                zip.closeEntry()
            }
        }
        // CRC verification pass (legacy testzip).
        val sections = BUNDLE_SECTIONS.associateWith { 0 }.toMutableMap()
        var entries = 0
        ZipFile(destination.toFile()).use { zip ->
            for (entry in zip.entries()) {
                entries++
                if (!entry.isDirectory) {
                    zip.getInputStream(entry).use { input -> input.readBytes() }
                }
                for (section in sections.keys) {
                    if (entry.name.startsWith(section)) sections[section] = sections.getValue(section) + 1
                }
            }
        }
        return BundleReport(
            file = destination.fileName.toString(),
            entries = entries,
            totalBytes = totalBytes,
            sections = sections,
        )
    }

    fun includeInBundle(relative: Path): Boolean {
        val parts = relative.map { it.toString() }
        if (parts.any { it in EXCLUDED_DIRS }) return false
        if (relative.fileName.toString() in EXCLUDED_FILES) return false
        if (relative.extension in EXCLUDED_SUFFIXES) return false
        return true
    }

    private val Path.extension: String
        get() {
            val name = fileName.toString()
            val dot = name.lastIndexOf('.')
            return if (dot >= 0) name.substring(dot) else ""
        }

    fun zipFiles(downloadDir: Path): List<Path> {
        if (!Files.isDirectory(downloadDir)) return emptyList()
        return Files.list(downloadDir).use { stream ->
            stream
                .filter { Files.isRegularFile(it) && it.fileName.toString().endsWith(".zip") }
                .sorted()
                .toList()
        }
    }

    /** Relative path → bytes for a zip tree, stripping a single common root segment. */
    fun zipTree(zipPath: Path, skillsRoot: Path): Map<String, ByteArray> {
        ZipFile(zipPath.toFile()).use { zip ->
            val entries = zip.entries().toList().filter { !it.isDirectory }
            require(entries.size <= MAX_ZIP_ENTRIES) {
                "zip has too many entries (max $MAX_ZIP_ENTRIES)"
            }
            val tops = entries.mapNotNull { entry ->
                entry.name.substringBefore("/", missingDelimiterValue = "")
                    .takeIf { "/" in entry.name }
            }.toSet()
            val root = if (tops.size == 1) {
                tops.single().takeIf { Files.isDirectory(skillsRoot.resolve(it)) }
            } else {
                null
            }
            val out = LinkedHashMap<String, ByteArray>()
            var totalBytes = 0L
            for (entry in entries) {
                val relative = if (root != null && entry.name.startsWith("$root/")) {
                    entry.name.removePrefix("$root/")
                } else {
                    entry.name
                }
                val entryOut = ByteArrayOutputStream()
                zip.getInputStream(entry).use { input ->
                    val buffer = ByteArray(8192)
                    var entryBytes = 0L
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        entryBytes += read
                        totalBytes += read
                        require(entryBytes <= MAX_ZIP_ENTRY_BYTES) {
                            "zip entry too large: ${entry.name} exceeds ${MAX_ZIP_ENTRY_BYTES / 1024 / 1024} MiB"
                        }
                        require(totalBytes <= MAX_ZIP_TOTAL_BYTES) {
                            "zip too large: exceeds ${MAX_ZIP_TOTAL_BYTES / 1024 / 1024} MiB uncompressed"
                        }
                        entryOut.write(buffer, 0, read)
                    }
                }
                out[relative] = entryOut.toByteArray()
            }
            return out
        }
    }

    fun dirTree(skillDir: Path): Map<String, ByteArray> =
        dirFiles(skillDir).associate { file ->
            skillDir.relativize(file).toString().replace('\\', '/') to Files.readAllBytes(file)
        }

    private fun zipHashes(zipPath: Path, skillsRoot: Path): Map<String, String> =
        zipTree(zipPath, skillsRoot).mapValues { (_, bytes) -> sha256Hex(bytes) }

    private fun dirHashes(skillDir: Path): Map<String, String> =
        dirTree(skillDir).mapValues { (_, bytes) -> sha256Hex(bytes) }

    private fun dirFiles(dir: Path): List<Path> {
        if (!Files.isDirectory(dir)) return emptyList()
        val out = mutableListOf<Path>()
        Files.walk(dir).use { stream ->
            stream.filter { Files.isRegularFile(it) }.forEach { out.add(it) }
        }
        return out.sorted()
    }

    companion object {
        // Zip-bomb guards for zipTree, the reader that consumes
        // downloaded skill zips (same pattern as the account store).
        // Skill trees are text, so these caps are generous headroom.
        const val MAX_ZIP_ENTRIES: Int = 8192
        const val MAX_ZIP_ENTRY_BYTES: Long = 64L * 1024 * 1024
        const val MAX_ZIP_TOTAL_BYTES: Long = 512L * 1024 * 1024
        val BUILD_TIMESTAMP: LocalDateTime = LocalDateTime.of(2026, 1, 1, 0, 0)
        val BUNDLE_ROOTS = listOf(
            "worklog.md", "scripts", "skills/colab-farm", "fabrica-guiones", "download",
        )
        val BUNDLE_SECTIONS = listOf(
            "scripts/", "skills/colab-farm/", "fabrica-guiones/", "download/",
        )
        val EXCLUDED_DIRS = setOf(
            ".git", "__pycache__", "node_modules", "tool-results", "tmp",
            "upload", "agent-ctx", "backups", "snapshots", "renders",
        )
        val EXCLUDED_FILES = setOf("stat-rush-feroz-render.mp4")
        val EXCLUDED_SUFFIXES = setOf(".pyc", ".pyo")
        val EXECUTABLE_SUFFIXES = setOf("py", "sh", "mjs")

        private fun sha256Hex(bytes: ByteArray): String {
            val digest = MessageDigest.getInstance("SHA-256")
            digest.update(bytes)
            return digest.digest().joinToString("") { "%02x".format(it) }
        }
    }
}
