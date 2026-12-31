package com.rotalex.videostudio.core.engine.render

import com.rotalex.videostudio.core.domain.CardParamValue
import com.rotalex.videostudio.core.domain.FrameChunk
import com.rotalex.videostudio.core.domain.FramePlan
import com.rotalex.videostudio.core.domain.FrameSpec
import com.rotalex.videostudio.core.engine.audio.sha256Hex
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption

/** Version factors of the chunk content key (strict-engine Phase 3; Phase 6 governs ABI formally). */
object ChunkCacheVersions {
    const val ENGINE: String = "strict-engine-1"
    const val PRESET_ABI: Int = 1
    const val SEED: String = "frame-deterministic"
    const val PIXEL_FORMAT: String = "png-rgba"
}

/** One frame's pixel-relevant spec inside the canonical chunk IR. */
@Serializable
data class ChunkIrFrame(
    val beatId: String,
    val onScreen: String?,
    val onText: String,
    val stack: List<String>,
    val cardParams: Map<String, CardParamValue>,
    val cueStartFrame: Int,
    val cueEndFrame: Int,
    val continuityKey: String?,
)

/**
 * Canonical IR of one chunk range: the frames it renders plus
 * the adjacent prev/next cue descriptors the renderer consults
 * for continuity and exit crossfade (the generated sources embed
 * the full-scene cue list, so neighbouring cue content is a real
 * pixel input at the edges).
 */
@Serializable
data class ChunkIr(
    val startFrame: Int,
    val endExclusive: Int,
    val frames: List<ChunkIrFrame>,
    val prevCue: ChunkIrFrame?,
    val nextCue: ChunkIrFrame?,
)

object ChunkIrBuilder {
    fun irFor(
        plan: FramePlan,
        chunk: FrameChunk,
    ): ChunkIr {
        val endExclusive = chunk.startFrame + chunk.frameCount

        fun spec(frame: FrameSpec): ChunkIrFrame =
            ChunkIrFrame(
                beatId = frame.beatId,
                onScreen = frame.onScreen,
                onText = frame.onText,
                stack = frame.stack,
                cardParams = frame.cardParams.toSortedMap(),
                cueStartFrame = frame.cueStartFrame,
                cueEndFrame = frame.cueEndFrame,
                continuityKey = frame.continuityKey,
            )
        return ChunkIr(
            startFrame = chunk.startFrame,
            endExclusive = endExclusive,
            frames = plan.frames.filter { it.index in chunk.startFrame until endExclusive }.map { spec(it) },
            prevCue = plan.frames.firstOrNull { it.index == chunk.startFrame - 1 }?.let { spec(it) },
            nextCue = plan.frames.firstOrNull { it.index == endExclusive }?.let { spec(it) },
        )
    }

    fun sha256(ir: ChunkIr): String {
        val canonical =
            Json {
                encodeDefaults = true
                prettyPrint = false
            }.encodeToString(ir)
        return sha256Hex(canonical.encodeToByteArray())
    }
}

/**
 * Every factor that can change a chunk's pixels. The key is the
 * sha256 of these factors in fixed order — a missing factor is
 * a silent wrong-frames bug, so each one is named here and
 * pinned by a test.
 */
data class ChunkKeyInputs(
    val irSha256: String,
    val themeSha256: String,
    val cardSourcesSha256: String,
    val binarySha256: String,
    val fontsSha256: String,
    val width: Int,
    val height: Int,
    val fpsRational: String,
    val pixelFormat: String = ChunkCacheVersions.PIXEL_FORMAT,
    val seed: String = ChunkCacheVersions.SEED,
    val engineVersion: String = ChunkCacheVersions.ENGINE,
    val presetAbiVersion: Int = ChunkCacheVersions.PRESET_ABI,
    val encoderConfig: String? = null,
)

/** Builds the CAS manifest stored for one rendered chunk. */
internal fun chunkManifest(
    key: String,
    inputs: ChunkKeyInputs,
    factors: ResumeKeyFactors,
    pngs: List<ResumePngEntry>,
): ChunkCacheManifest =
    ChunkCacheManifest(
        key = key,
        irSha256 = inputs.irSha256,
        themeSha256 = inputs.themeSha256,
        framesSha256 = factors.framesSha256,
        density = factors.density,
        size = factors.size,
        width = factors.width,
        height = factors.height,
        cardSourcesSha256 = factors.cardSourcesSha256,
        binarySha256 = factors.binarySha256,
        fontsSha256 = factors.fontsSha256,
        encoderConfig = inputs.encoderConfig,
        pngs = pngs,
    )

object ChunkKeys {
    fun compute(inputs: ChunkKeyInputs): String {
        val lines =
            listOf(
                "v1",
                "ir=${inputs.irSha256}",
                "theme=${inputs.themeSha256}",
                "cards=${inputs.cardSourcesSha256}",
                "binary=${inputs.binarySha256}",
                "fonts=${inputs.fontsSha256}",
                "res=${inputs.width}x${inputs.height}",
                "fps=${inputs.fpsRational}",
                "px=${inputs.pixelFormat}",
                "seed=${inputs.seed}",
                "engine=${inputs.engineVersion}",
                "abi=${inputs.presetAbiVersion}",
                "encoder=${inputs.encoderConfig ?: "png"}",
            )
        return sha256Hex(lines.joinToString("\n").encodeToByteArray())
    }
}

/** CAS chunk manifest: key factors plus the recorded PNG blobs it references. */
@Serializable
data class ChunkCacheManifest(
    val schemaVersion: Int = SCHEMA_VERSION,
    val key: String,
    val irSha256: String,
    val themeSha256: String,
    val framesSha256: String,
    val density: Int,
    val size: String,
    val width: Int,
    val height: Int,
    val cardSourcesSha256: String,
    val binarySha256: String,
    val fontsSha256: String,
    val encoderConfig: String? = null,
    val pngs: List<ResumePngEntry>,
) {
    companion object {
        const val SCHEMA_VERSION: Int = 1
    }
}

/**
 * Content-addressed chunk cache (strict-engine Phase 3).
 *
 * Layout under [root]: `blobs/<hh>/<sha256>` for PNG contents,
 * `chunks/<hh>/<key>/manifest.json` for chunk entries, `pins/`
 * markers for in-use keys, `tmp/` staging. Writes are atomic
 * (temp + rename on the same filesystem); reads verify every
 * blob's size and sha256 and the PNG dimensions — a corrupt
 * entry is evicted and reported as a miss. The whole cache is
 * deletable at any time: a miss only costs a re-render.
 */
@Suppress("TooManyFunctions") // one cohesive store: public API plus its layout/eviction internals
class ChunkContentCache(
    private val root: Path,
    private val quotaBytes: Long = DEFAULT_QUOTA_BYTES,
) {
    private val json =
        Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
        }

    /** Verified manifest for [key] at the expected geometry, or null on miss/corruption. */
    fun get(
        key: String,
        width: Int,
        height: Int,
    ): ChunkCacheManifest? {
        val manifest = readManifest(key) ?: return null
        val valid =
            manifest.width == width &&
                manifest.height == height &&
                manifest.pngs.all { entry ->
                    val blob = blobPath(entry.sha256)
                    Files.isRegularFile(blob) &&
                        Files.size(blob) == entry.bytes &&
                        sha256Hex(Files.readAllBytes(blob)) == entry.sha256 &&
                        pngDimensionsOrNull(blob) == (width to height)
                }
        if (!valid) deleteChunk(key)
        return if (valid) manifest else null
    }

    /** Copies the verified blobs of [key] into [targetDir]; returns the manifest on a hit. */
    fun materialize(
        key: String,
        targetDir: Path,
        width: Int,
        height: Int,
    ): ChunkCacheManifest? {
        val manifest = get(key, width, height) ?: return null
        Files.createDirectories(targetDir)
        for (entry in manifest.pngs) {
            Files.copy(blobPath(entry.sha256), targetDir.resolve(entry.name), StandardCopyOption.REPLACE_EXISTING)
        }
        touchManifest(key)
        return manifest
    }

    /**
     * Stores chunk PNGs from [sourceDir] under [manifest]'s key.
     * Returns false on the early cutoff: a valid entry already
     * exists, so nothing is rewritten. Identical PNG contents
     * across chunks share one blob.
     */
    fun put(
        manifest: ChunkCacheManifest,
        sourceDir: Path,
    ): Boolean {
        if (get(manifest.key, manifest.width, manifest.height) != null) return false
        Files.createDirectories(root.resolve(TMP_DIR))
        val staging = Files.createTempDirectory(root.resolve(TMP_DIR), "chunk-")
        var stored = false
        try {
            stored = stageAndMove(manifest, sourceDir, staging)
        } finally {
            if (!stored) deleteRecursively(staging)
        }
        if (stored) evictIfNeeded(protectedKey = manifest.key)
        return stored
    }

    private fun stageAndMove(
        manifest: ChunkCacheManifest,
        sourceDir: Path,
        staging: Path,
    ): Boolean {
        stageBlobs(manifest, sourceDir)
        Files.writeString(
            staging.resolve(MANIFEST_FILE),
            json.encodeToString(manifest) + "\n",
        )
        val dest = chunkDir(manifest.key)
        if (Files.isDirectory(dest)) return false
        Files.createDirectories(dest.parent)
        moveAtomic(staging, dest)
        return true
    }

    /** Verified encoded segment for [key] under [encoderLabel], or null on miss/corruption. */
    fun getSegment(
        key: String,
        encoderLabel: String,
    ): Path? {
        val segment = segmentPath(key, encoderLabel)
        val sidecar = segment.resolveSibling(segment.fileName.toString() + ".sha256")
        val expected =
            if (Files.isRegularFile(segment)) {
                runCatching { Files.readString(sidecar) }.getOrNull()?.trim()
            } else {
                null
            }
        val valid =
            expected != null &&
                sha256Hex(Files.readAllBytes(segment)) == expected &&
                Files.size(segment) > 0
        if (!valid) {
            Files.deleteIfExists(segment)
            Files.deleteIfExists(sidecar)
        }
        return if (valid) segment else null
    }

    /** Stores [source] as the encoded segment of [key] under [encoderLabel]; returns the stored path. */
    fun putSegment(
        key: String,
        encoderLabel: String,
        source: Path,
    ): Path {
        val dest = segmentPath(key, encoderLabel)
        Files.createDirectories(dest.parent)
        val temp = dest.resolveSibling(dest.fileName.toString() + ".tmp-" + stagingId())
        Files.copy(source, temp, StandardCopyOption.REPLACE_EXISTING)
        moveAtomic(temp, dest)
        val sidecar = dest.resolveSibling(dest.fileName.toString() + ".sha256")
        val sidecarTemp = dest.resolveSibling(dest.fileName.toString() + ".sha256.tmp-" + stagingId())
        Files.writeString(sidecarTemp, sha256Hex(Files.readAllBytes(dest)) + "\n")
        moveAtomic(sidecarTemp, sidecar)
        return dest
    }

    private fun segmentFileName(encoderLabel: String): String {
        val digest = sha256Hex(encoderLabel.encodeToByteArray()).take(SEGMENT_HASH_PREFIX_CHARS)
        return "segment-$digest.mp4"
    }

    private fun segmentPath(
        key: String,
        encoderLabel: String,
    ): Path = chunkDir(key).resolve(segmentFileName(encoderLabel))

    fun pin(key: String) {
        Files.createDirectories(root.resolve(PINS_DIR))
        runCatching { Files.createFile(pinPath(key)) }
    }

    fun unpin(key: String) {
        Files.deleteIfExists(pinPath(key))
    }

    fun isPinned(key: String): Boolean = Files.isRegularFile(pinPath(key))

    /** Deletes every unpinned chunk not in [liveKeys], then blobs no surviving manifest references. */
    fun gc(liveKeys: Set<String>) {
        for (key in chunkKeys()) {
            if (key !in liveKeys && !isPinned(key)) deleteChunk(key)
        }
        collectOrphanBlobs()
    }

    fun totalBytes(): Long = treeSize(root.resolve(BLOBS_DIR)) + treeSize(root.resolve(CHUNKS_DIR))

    private fun stageBlobs(
        manifest: ChunkCacheManifest,
        sourceDir: Path,
    ) {
        for (entry in manifest.pngs) {
            val dest = blobPath(entry.sha256)
            if (Files.isRegularFile(dest)) continue
            val bytes = Files.readAllBytes(sourceDir.resolve(entry.name))
            check(sha256Hex(bytes) == entry.sha256) { "source PNG changed while storing: ${entry.name}" }
            Files.createDirectories(dest.parent)
            val temp = dest.resolveSibling(entry.sha256 + ".tmp-" + stagingId())
            Files.write(temp, bytes)
            moveAtomic(temp, dest)
        }
    }

    private fun stagingId(): String =
        java.util.UUID
            .randomUUID()
            .toString()

    private fun readManifest(key: String): ChunkCacheManifest? {
        val file = chunkDir(key).resolve(MANIFEST_FILE)
        val manifest =
            if (!Files.isRegularFile(file)) {
                null
            } else {
                runCatching { json.decodeFromString<ChunkCacheManifest>(Files.readString(file)) }.getOrNull()
            }
        return manifest?.takeIf { it.key == key && it.schemaVersion == ChunkCacheManifest.SCHEMA_VERSION }
    }

    private fun touchManifest(key: String) {
        runCatching {
            Files.setLastModifiedTime(
                chunkDir(key).resolve(MANIFEST_FILE),
                java.nio.file.attribute.FileTime
                    .fromMillis(System.currentTimeMillis()),
            )
        }
    }

    // detekt false positive: the elvis-break victim path is reachable whenever over quota.
    @Suppress("UnreachableCode")
    private fun evictIfNeeded(protectedKey: String) {
        var guard = 0
        while (totalBytes() > quotaBytes && guard++ <= MAX_EVICTION_ROUNDS) {
            val victim =
                chunkKeys()
                    .filter { it != protectedKey && !isPinned(it) }
                    .minByOrNull { manifestMtime(it) }
                    ?: break
            deleteChunk(victim)
            collectOrphanBlobs()
        }
    }

    private fun manifestMtime(key: String): Long {
        val file = chunkDir(key).resolve(MANIFEST_FILE)
        return runCatching { Files.getLastModifiedTime(file).toMillis() }.getOrDefault(0L)
    }

    private fun collectOrphanBlobs() {
        val referenced = chunkKeys().flatMap { key -> readManifest(key)?.pngs.orEmpty().map { it.sha256 } }.toSet()
        val blobsDir = root.resolve(BLOBS_DIR)
        if (!Files.isDirectory(blobsDir)) return
        Files.walk(blobsDir).use { stream ->
            stream
                .filter { Files.isRegularFile(it) }
                .filter { it.fileName.toString() !in referenced }
                .forEach { Files.deleteIfExists(it) }
        }
    }

    private fun deleteChunk(key: String) {
        val dir = chunkDir(key)
        if (Files.isDirectory(dir)) deleteRecursively(dir)
    }

    private fun deleteRecursively(dir: Path) {
        if (!Files.isDirectory(dir)) return
        Files.walk(dir).use { stream ->
            stream.sorted(Comparator.reverseOrder()).forEach { Files.deleteIfExists(it) }
        }
    }

    private fun chunkKeys(): List<String> {
        val chunksDir = root.resolve(CHUNKS_DIR)
        if (!Files.isDirectory(chunksDir)) return emptyList()
        return Files.list(chunksDir).use { stream ->
            stream
                .filter { Files.isDirectory(it) }
                .flatMap { hh ->
                    val keys =
                        Files.list(hh).use { inner ->
                            inner.filter { Files.isDirectory(it) }.map { it.fileName.toString() }.toList()
                        }
                    keys.stream()
                }.toList()
        }
    }

    private fun treeSize(dir: Path): Long {
        if (!Files.isDirectory(dir)) return 0
        return Files.walk(dir).use { stream ->
            stream.filter { Files.isRegularFile(it) }.mapToLong { Files.size(it) }.sum()
        }
    }

    private fun blobPath(sha256: String): Path = root.resolve(BLOBS_DIR).resolve(sha256.take(2)).resolve(sha256)

    private fun chunkDir(key: String): Path = root.resolve(CHUNKS_DIR).resolve(key.take(2)).resolve(key)

    private fun pinPath(key: String): Path = root.resolve(PINS_DIR).resolve(key)

    // The fallback move IS the handling when the filesystem cannot rename atomically.
    @Suppress("SwallowedException")
    private fun moveAtomic(
        source: Path,
        dest: Path,
    ) {
        try {
            Files.move(source, dest, StandardCopyOption.ATOMIC_MOVE)
        } catch (error: AtomicMoveNotSupportedException) {
            Files.move(source, dest, StandardCopyOption.REPLACE_EXISTING)
        }
    }

    companion object {
        const val DEFAULT_QUOTA_BYTES: Long = 2L * 1024 * 1024 * 1024
        private const val MAX_EVICTION_ROUNDS: Int = 1000
        private const val BLOBS_DIR: String = "blobs"
        private const val CHUNKS_DIR: String = "chunks"
        private const val PINS_DIR: String = "pins"
        private const val TMP_DIR: String = "tmp"
        private const val MANIFEST_FILE: String = "manifest.json"
        private const val SEGMENT_HASH_PREFIX_CHARS: Int = 12
    }
}
