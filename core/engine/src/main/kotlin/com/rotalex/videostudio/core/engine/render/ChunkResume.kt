package com.rotalex.videostudio.core.engine.render

import com.rotalex.videostudio.core.engine.audio.sha256Hex
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest

/** One rendered PNG recorded in a chunk's resume metadata. */
@Serializable
data class ResumePngEntry(
    val name: String,
    val sha256: String,
    val bytes: Long,
)

/**
 * Shared resume-key factors (strict-engine Phase 1): everything
 * that changes pixels without changing the generated `Frames.kt`
 * — output geometry, card source code, fast-compose binary and
 * declared font files.
 */
@Serializable
data class ResumeKeyFactors(
    val framesSha256: String,
    val density: Int,
    val size: String,
    val width: Int,
    val height: Int,
    val cardSourcesSha256: String,
    val binarySha256: String,
    val fontsSha256: String,
)

/**
 * Per-chunk resume metadata: the key factors plus the recorded
 * PNG entries they vouch for.
 */
@Serializable
data class ChunkResumeMetadata(
    val schemaVersion: Int = SCHEMA_VERSION,
    val framesSha256: String,
    val density: Int,
    val size: String,
    val width: Int,
    val height: Int,
    val cardSourcesSha256: String,
    val binarySha256: String,
    val fontsSha256: String,
    val pngs: List<ResumePngEntry>,
) {
    companion object {
        const val SCHEMA_VERSION: Int = 1
    }
}

/**
 * Reads/writes chunk resume metadata and decides chunk reuse.
 *
 * A chunk is reusable only when every key factor matches AND
 * every recorded PNG still hashes to its recorded bytes at the
 * expected dimensions (a truncated or corrupted PNG with a
 * correct count is re-rendered, never reused). Directories that
 * predate metadata fall back to the legacy check — generated
 * `Frames.kt` equality, exact PNG count and PNG dimensions —
 * which still blocks draft-geometry reuse; new renders always
 * write metadata. A present-but-unreadable metadata file is
 * never trusted.
 */
object ChunkResumeStore {
    const val METADATA_FILE: String = "resume.json"

    private val json =
        Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
        }

    fun write(
        dir: Path,
        metadata: ChunkResumeMetadata,
    ) {
        Files.createDirectories(dir)
        Files.writeString(dir.resolve(METADATA_FILE), json.encodeToString(metadata) + "\n")
    }

    fun read(dir: Path): ChunkResumeMetadata? {
        val file = dir.resolve(METADATA_FILE)
        if (!Files.isRegularFile(file)) return null
        return runCatching { json.decodeFromString<ChunkResumeMetadata>(Files.readString(file)) }.getOrNull()
    }

    fun metadataPresent(dir: Path): Boolean = Files.isRegularFile(dir.resolve(METADATA_FILE))

    fun isResumable(
        dir: Path,
        generatedFrames: String?,
        factors: ResumeKeyFactors,
        frameCount: Int,
    ): Boolean {
        val framesSha256 = generatedFrames?.let { sha256Hex(it.encodeToByteArray()) }
        val dirPngs = pngFiles(dir)
        val reusable =
            if (metadataPresent(dir)) {
                val stored = read(dir)
                stored != null && stored.matches(factors) && pngsMatch(dir, stored.pngs, factors)
            } else {
                val existingFrames = dir.resolve("Frames.kt")
                framesSha256 != null &&
                    Files.isRegularFile(existingFrames) &&
                    sha256Hex(Files.readAllBytes(existingFrames)) == framesSha256 &&
                    dirPngs.all { pngDimensionsOrNull(it) == (factors.width to factors.height) }
            }
        return framesSha256 == factors.framesSha256 && dirPngs.size == frameCount && reusable
    }

    /** Recorded entries for the PNGs a fresh render produced, sorted by name. */
    fun pngEntries(
        dir: Path,
        fileNames: List<String>,
    ): List<ResumePngEntry> =
        fileNames.sorted().map { name ->
            val file = dir.resolve(name)
            val bytes = Files.readAllBytes(file)
            ResumePngEntry(name = name, sha256 = sha256Hex(bytes), bytes = bytes.size.toLong())
        }

    /** Deletes rendered PNGs and stale resume metadata before a chunk re-renders. */
    fun cleanForRender(dir: Path) {
        if (!Files.isDirectory(dir)) return
        pngFiles(dir).forEach { Files.deleteIfExists(it) }
        Files.deleteIfExists(dir.resolve(METADATA_FILE))
    }

    fun pngFiles(dir: Path): List<Path> {
        if (!Files.isDirectory(dir)) return emptyList()
        return Files.list(dir).use { stream ->
            stream
                .filter { Files.isRegularFile(it) && it.fileName.toString().endsWith(".png") }
                .sorted()
                .toList()
        }
    }

    /**
     * SHA-256 over the font files under [dirs] (relative path +
     * size + content hash, sorted), or `"none"` when no declared
     * font directory holds any font file. Font identity is only
     * as declared: these directories are the operator-facing seam
     * until fonts are bundled/pinned (Phase 6).
     */
    fun fontsSha256(dirs: List<Path>): String {
        val files =
            dirs
                .filter { Files.isDirectory(it) }
                .flatMap { root ->
                    Files.walk(root).use { stream ->
                        stream
                            .filter { Files.isRegularFile(it) && isFontFile(it) }
                            .map { root to it }
                            .toList()
                    }
                }.sortedBy { it.second.toString() }
        return if (files.isEmpty()) {
            "none"
        } else {
            val digest = MessageDigest.getInstance("SHA-256")
            for ((root, file) in files) {
                val bytes = Files.readAllBytes(file)
                digest.update(root.relativize(file).toString().encodeToByteArray())
                digest.update(0)
                digest.update(file.fileName.toString().encodeToByteArray())
                digest.update(bytes.size.toString().encodeToByteArray())
                digest.update(sha256Hex(bytes).encodeToByteArray())
            }
            digest.digest().joinToString("") { "%02x".format(it) }
        }
    }
}

private fun ChunkResumeMetadata.matches(factors: ResumeKeyFactors): Boolean =
    schemaVersion == ChunkResumeMetadata.SCHEMA_VERSION &&
        framesSha256 == factors.framesSha256 &&
        density == factors.density &&
        size == factors.size &&
        width == factors.width &&
        height == factors.height &&
        cardSourcesSha256 == factors.cardSourcesSha256 &&
        binarySha256 == factors.binarySha256 &&
        fontsSha256 == factors.fontsSha256

private fun pngsMatch(
    dir: Path,
    entries: List<ResumePngEntry>,
    factors: ResumeKeyFactors,
): Boolean =
    entries.all { entry ->
        val file = dir.resolve(entry.name)
        Files.isRegularFile(file) &&
            Files.size(file) == entry.bytes &&
            sha256Hex(Files.readAllBytes(file)) == entry.sha256 &&
            pngDimensionsOrNull(file) == (factors.width to factors.height)
    }

private const val PNG_MIN_HEADER_BYTES: Int = 24
private const val PNG_SIGNATURE_OFFSET: Int = 0
private const val PNG_SIGNATURE_SIZE: Int = 8
private const val PNG_IHDR_TYPE_OFFSET: Int = 12
private const val PNG_IHDR_TYPE_SIZE: Int = 4
private const val PNG_WIDTH_OFFSET: Int = 16
private const val PNG_HEIGHT_OFFSET: Int = 20

private fun hasValidPngHeader(bytes: ByteArray?): Boolean =
    bytes != null &&
        bytes.size >= PNG_MIN_HEADER_BYTES &&
        String(bytes, PNG_SIGNATURE_OFFSET, PNG_SIGNATURE_SIZE, Charsets.ISO_8859_1) == "\u0089PNG\r\n\u001A\n" &&
        String(bytes, PNG_IHDR_TYPE_OFFSET, PNG_IHDR_TYPE_SIZE, Charsets.US_ASCII) == "IHDR"

/** IHDR dimensions of a PNG file, or null when unreadable/truncated. */
internal fun pngDimensionsOrNull(path: Path): Pair<Int, Int>? {
    val bytes = runCatching { Files.readAllBytes(path) }.getOrNull()
    return if (bytes == null || !hasValidPngHeader(bytes)) {
        null
    } else {
        val buffer = ByteBuffer.wrap(bytes).order(ByteOrder.BIG_ENDIAN)
        buffer.getInt(PNG_WIDTH_OFFSET) to buffer.getInt(PNG_HEIGHT_OFFSET)
    }
}

private val FONT_EXTENSIONS = listOf(".ttf", ".otf", ".woff", ".woff2")

private fun isFontFile(path: Path): Boolean {
    val name = path.fileName.toString().lowercase()
    return FONT_EXTENSIONS.any { name.endsWith(it) }
}
