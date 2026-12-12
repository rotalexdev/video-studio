package com.rotalex.videostudio.core.engine.snapshot

import com.rotalex.videostudio.core.domain.SnapshotFinding
import com.rotalex.videostudio.core.domain.SnapshotInfo
import com.rotalex.videostudio.core.domain.SnapshotReport
import java.io.BufferedOutputStream
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.Path
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

/** Raised when a snapshot operation cannot proceed (broken zip, not a package, unsafe entry). */
class SnapshotException(message: String) : Exception(message)

/**
 * Package snapshots (legacy T37): cheap event insurance before a
 * massive re-render or migration. A snapshot always carries the
 * package audio, manifest, replanned script, captions and publish
 * assets, and excludes `render.mp4` by default (regenerable).
 *
 * Zips are byte-reproducible: fixed entry order, fixed
 * 1980-01-01 timestamps and the `0644` external attributes of the
 * legacy writer. Restore verifies CRCs before writing anything and
 * refuses entries that would escape the destination package dir.
 */
class SnapshotManager {

    fun snapshotsDir(payloadRoot: Path): Path =
        payloadRoot.resolve("fabrica-guiones").resolve("snapshots")

    fun packagesDir(payloadRoot: Path): Path =
        payloadRoot.resolve("fabrica-guiones").resolve("salidas")

    /** Package directory names holding a manifest, sorted. */
    fun packageSlugs(payloadRoot: Path): List<String> {
        val salidas = packagesDir(payloadRoot)
        if (!Files.isDirectory(salidas)) return emptyList()
        return Files.list(salidas).use { stream ->
            stream
                .filter { Files.isDirectory(it) && Files.isRegularFile(it.resolve("manifest.json")) }
                .map { it.fileName.toString() }
                .sorted()
                .toList()
        }
    }

    /** Relative paths a snapshot of [pkgDir] carries, in legacy entry order. */
    fun includedPaths(pkgDir: Path, withRender: Boolean): List<Path> {
        val out = mutableListOf<Path>()
        for (name in INCLUDED_FILES) {
            val file = pkgDir.resolve(name)
            if (Files.isRegularFile(file)) out.add(file)
        }
        for (dirName in INCLUDED_DIRS) {
            val dir = pkgDir.resolve(dirName)
            if (Files.isDirectory(dir)) {
                val found = mutableListOf<Path>()
                Files.walk(dir).use { stream ->
                    stream.filter { Files.isRegularFile(it) }.forEach { found.add(it) }
                }
                found.sort()
                out.addAll(found)
            }
        }
        if (withRender) {
            val render = pkgDir.resolve("render.mp4")
            if (Files.isRegularFile(render)) out.add(render)
        }
        return out.filter { it.fileName.toString() !in EXCLUDED_NAMES }
    }

    /**
     * Creates `<slug>-<date>.zip` for one package (same-day recreation
     * replaces, like the legacy tool). Returns the zip and entry count.
     */
    fun create(payloadRoot: Path, slug: String, date: LocalDate, withRender: Boolean): Pair<Path, Int> {
        val pkgDir = packagesDir(payloadRoot).resolve(slug)
        if (!Files.isRegularFile(pkgDir.resolve("manifest.json"))) {
            throw SnapshotException("$slug: not a package (no manifest.json)")
        }
        val snapshots = snapshotsDir(payloadRoot)
        Files.createDirectories(snapshots)
        val zipPath = snapshots.resolve("$slug-$date.zip")
        val paths = includedPaths(pkgDir, withRender)
        ZipOutputStream(BufferedOutputStream(FileOutputStream(zipPath.toFile()))).use { zip ->
            zip.setLevel(6)
            for (path in paths) {
                // Zip entry names always use '/' (Windows relativize yields '\').
                val entry = ZipEntry("$slug/${pkgDir.relativize(path).toString().replace('\\', '/')}")
                entry.method = ZipEntry.DEFLATED
                entry.timeLocal = ZIP_TIMESTAMP
                zip.putNextEntry(entry)
                zip.write(Files.readAllBytes(path))
                zip.closeEntry()
            }
        }
        return zipPath to paths.size
    }

    /** A healthy zip opens, passes CRC checks and carries its slug manifest. */
    fun verify(zipPath: Path): Pair<Boolean, String> {
        return try {
            ZipFile(zipPath.toFile()).use { zip ->
                val entries = zip.entries().toList()
                if (entries.size > MAX_ZIP_ENTRIES) {
                    return false to "too many entries (max $MAX_ZIP_ENTRIES)"
                }
                if (entries.none { it.name.endsWith("/manifest.json") }) {
                    return false to "no manifest.json inside"
                }
                var totalBytes = 0L
                for (entry in entries) {
                    if (entry.isDirectory) continue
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
                        }
                    }
                }
                true to "${entries.size} entries"
            }
        } catch (error: Exception) {
            false to "unreadable zip: ${error.message ?: error}"
        }
    }

    /**
     * Restores a verified snapshot under `salidas/<dest>/`, stripping
     * the slug prefix segment. Entries escaping the destination are
     * refused before anything is written for that entry.
     */
    fun restore(payloadRoot: Path, zipPath: Path, destinationSlug: String? = null): Pair<Path, Int> {
        val (ok, detail) = verify(zipPath)
        if (!ok) throw SnapshotException("broken snapshot ($detail): not restoring")
        val salidas = packagesDir(payloadRoot)
        ZipFile(zipPath.toFile()).use { zip ->
            val entries = zip.entries().toList().filter { !it.isDirectory }
            val firstParts = entries.firstOrNull()?.name
                ?.replace('\\', '/')
                ?.split("/")?.filter { it.isNotEmpty() && it != "." }.orEmpty()
            val slug = destinationSlug
                ?: firstParts.firstOrNull()
                ?: slugOfZip(zipPath.fileName.toString())
            val targetDir = salidas.resolve(slug).normalize()
            var written = 0
            var totalBytes = 0L
            for (entry in entries) {
                val parts = entry.name.replace('\\', '/')
                    .split("/").filter { it.isNotEmpty() && it != "." }
                if (parts.isEmpty()) continue
                val relative = if (parts.size > 1) parts.drop(1) else parts
                val target = targetDir.resolve(relative.joinToString("/")).normalize()
                if (!target.startsWith(targetDir)) {
                    throw SnapshotException("unsafe entry '${entry.name}': escapes the package dir")
                }
                Files.createDirectories(target.parent)
                Files.newOutputStream(target).use { out ->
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
                            out.write(buffer, 0, read)
                        }
                    }
                }
                written++
            }
            return targetDir to written
        }
    }

    /** Deletes all but the last [keep] snapshots per slug; returns the deleted paths. */
    fun purge(payloadRoot: Path, keep: Int): List<Path> {
        val snapshots = snapshotsDir(payloadRoot)
        if (!Files.isDirectory(snapshots)) return emptyList()
        val bySlug = mutableMapOf<String, MutableList<Path>>()
        for (zip in listZips(snapshots)) {
            bySlug.getOrPut(slugOfZip(zip.fileName.toString())) { mutableListOf() }.add(zip)
        }
        val deleted = mutableListOf<Path>()
        for ((_, zips) in bySlug) {
            if (zips.size > keep) {
                for (zip in zips.dropLast(keep.coerceAtLeast(0))) {
                    Files.delete(zip)
                    deleted.add(zip)
                }
            }
        }
        return deleted
    }

    /** Lists every snapshot zip with its health verdict, sorted by name. */
    fun list(payloadRoot: Path): List<SnapshotInfo> {
        val snapshots = snapshotsDir(payloadRoot)
        if (!Files.isDirectory(snapshots)) return emptyList()
        return listZips(snapshots).map { zip ->
            val (ok, detail) = verify(zip)
            SnapshotInfo(
                name = zip.fileName.toString(),
                ok = ok,
                detail = detail,
                sizeKb = Files.size(zip) / 1024,
            )
        }
    }

    /** The S0/S1/S2 gate evaluation over the current payload state. */
    fun gate(payloadRoot: Path): SnapshotReport {
        val findings = mutableListOf<SnapshotFinding>()
        val snapshotsDir = snapshotsDir(payloadRoot)
        val zips = if (Files.isDirectory(snapshotsDir)) listZips(snapshotsDir) else emptyList()
        val seenSlugs = mutableSetOf<String>()
        for (zip in zips) {
            val (ok, detail) = verify(zip)
            val slug = slugOfZip(zip.fileName.toString())
            seenSlugs += slug
            if (!ok) {
                findings += SnapshotFinding(
                    severity = "FAIL",
                    rule = "S2-roto",
                    detail = "${zip.fileName}: $detail",
                )
            }
        }
        val packages = packageSlugs(payloadRoot)
        for (slug in packages) {
            if (slug !in seenSlugs) {
                findings += SnapshotFinding(
                    severity = "AVISO",
                    rule = "S1-sin-snapshot",
                    detail = "$slug: no snapshot — snapshot --crear $slug",
                )
            }
        }
        if (!Files.isDirectory(snapshotsDir)) {
            findings += SnapshotFinding(
                severity = "AVISO",
                rule = "S0-sin-dir",
                detail = "no snapshots directory — run snapshot --crear todos",
            )
        }
        return SnapshotReport(
            packages = packages.size,
            snapshots = zips.size,
            findings = findings,
        )
    }

    private fun listZips(snapshotsDir: Path): List<Path> {
        return Files.list(snapshotsDir).use { stream ->
            stream
                .filter { Files.isRegularFile(it) && it.fileName.toString().endsWith(".zip") }
                .sorted()
                .toList()
        }
    }

    companion object {
        // Zip-bomb guards for verify/restore (same pattern as the
        // account store). Snapshot packages legitimately carry hundreds
        // of frame/audio files and an optional render.mp4, so the caps
        // are wide but still bound a hostile archive.
        const val MAX_ZIP_ENTRIES: Int = 8192
        const val MAX_ZIP_ENTRY_BYTES: Long = 256L * 1024 * 1024
        const val MAX_ZIP_TOTAL_BYTES: Long = 2L * 1024 * 1024 * 1024
        val INCLUDED_FILES = listOf(
            "manifest.json", "guion-replanado.yaml", "cues.json", "track.json",
            "captions.srt", "captions.ass", "stage.html",
            "subs-beats.srt", "subs-beats.vtt", "render_report.json",
        )
        val INCLUDED_DIRS = listOf("audio", "posters", "covers", "publish")
        val EXCLUDED_NAMES = setOf(".DS_Store")
        val ZIP_TIMESTAMP: LocalDateTime = LocalDateTime.of(1980, 1, 1, 0, 0)

        /** `<slug>-YYYY-MM-DD.zip` → slug (the date has three dash parts). */
        fun slugOfZip(fileName: String): String {
            val stem = fileName.removeSuffix(".zip")
            val parts = stem.split("-")
            return if (parts.size > 3) parts.dropLast(3).joinToString("-") else stem
        }
    }
}
