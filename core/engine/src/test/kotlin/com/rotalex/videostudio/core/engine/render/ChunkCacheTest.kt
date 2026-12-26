package com.rotalex.videostudio.core.engine.render

import com.rotalex.videostudio.core.domain.Beat
import com.rotalex.videostudio.core.domain.FrameChunk
import com.rotalex.videostudio.core.domain.Script
import com.rotalex.videostudio.core.engine.audio.sha256Hex
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ChunkCacheTest {
    @TempDir
    lateinit var temp: Path

    private fun pngBytes(
        width: Int = 1080,
        height: Int = 1920,
        payload: ByteArray = byteArrayOf(1, 2, 3),
    ): ByteArray {
        val buffer = ByteBuffer.allocate(33 + payload.size).order(ByteOrder.BIG_ENDIAN)
        buffer.put(byteArrayOf(137.toByte(), 80, 78, 71, 13, 10, 26, 10))
        buffer.putInt(13)
        buffer.put("IHDR".encodeToByteArray())
        buffer.putInt(width)
        buffer.putInt(height)
        buffer.put(byteArrayOf(8, 2, 0, 0, 0))
        buffer.putInt(0)
        buffer.put(payload)
        return buffer.array()
    }

    private fun baseInputs() =
        ChunkKeyInputs(
            irSha256 = "ir-base",
            themeSha256 = "theme-base",
            cardSourcesSha256 = "cards-base",
            binarySha256 = "binary-base",
            fontsSha256 = "fonts-base",
            width = 1080,
            height = 1920,
            fpsRational = "30/1",
        )

    private fun baseFactors() =
        ResumeKeyFactors(
            framesSha256 = "frames-base",
            density = 4,
            size = "270x480",
            width = 1080,
            height = 1920,
            cardSourcesSha256 = "cards-base",
            binarySha256 = "binary-base",
            fontsSha256 = "fonts-base",
        )

    @Test
    fun `every key factor invalidates the chunk key`() {
        val base = ChunkKeys.compute(baseInputs())
        val variants =
            listOf(
                baseInputs().copy(irSha256 = "ir-x"),
                baseInputs().copy(themeSha256 = "theme-x"),
                baseInputs().copy(cardSourcesSha256 = "cards-x"),
                baseInputs().copy(binarySha256 = "binary-x"),
                baseInputs().copy(fontsSha256 = "fonts-x"),
                baseInputs().copy(width = 720),
                baseInputs().copy(height = 1280),
                baseInputs().copy(fpsRational = "24/1"),
                baseInputs().copy(pixelFormat = "yuv420p"),
                baseInputs().copy(seed = "other-seed"),
                baseInputs().copy(engineVersion = "other-engine"),
                baseInputs().copy(presetAbiVersion = 99),
                baseInputs().copy(encoderConfig = "libx264:medium:18"),
            )
        for (variant in variants) {
            assertNotEquals(base, ChunkKeys.compute(variant), "variant $variant must change the key")
        }
        assertEquals(base, ChunkKeys.compute(baseInputs()))
    }

    private fun script(): Script =
        Script(
            style = "concept-drop",
            account = "riqueza_mental",
            duration = 8.0,
            voiceWpm = 155,
            topic = "Cache intervals",
            beats =
                (0 until 4).map { index ->
                    Beat(
                        id = "beat-$index",
                        role = "Definición",
                        tIn = index * 2.0,
                        tOut = index * 2.0 + 2.0,
                        onScreen = "narrative/definition-card",
                        onText = "TEXT $index",
                        voice = "voice $index",
                    )
                },
        )

    @Test
    fun `ir changes only where the edit and its neighbours live`() {
        val plan = FramePlanner().plan(script(), slug = "cache-test")
        val edited =
            script().copy(
                beats =
                    script().beats.mapIndexed { index, beat ->
                        if (index == 2) beat.copy(onText = "EDITED") else beat
                    },
            )
        val editedPlan = FramePlanner().plan(edited, slug = "cache-test")
        val chunk = FrameChunk(index = 0, startFrame = 0, frameCount = 60)

        fun irHash(
            p: com.rotalex.videostudio.core.domain.FramePlan,
            c: FrameChunk,
        ) = ChunkIrBuilder.sha256(ChunkIrBuilder.irFor(p, c))

        val chunk0 = FrameChunk(index = 0, startFrame = 0, frameCount = 60)
        val chunk1 = FrameChunk(index = 1, startFrame = 60, frameCount = 60)
        val chunk2 = FrameChunk(index = 2, startFrame = 120, frameCount = 60)
        val chunk3 = FrameChunk(index = 3, startFrame = 180, frameCount = 60)
        assertEquals(irHash(plan, chunk0), irHash(editedPlan, chunk0), "chunk 0 IR must not change")
        assertNotEquals(irHash(plan, chunk1), irHash(editedPlan, chunk1), "chunk 1 next-cue context changed")
        assertNotEquals(irHash(plan, chunk2), irHash(editedPlan, chunk2), "chunk 2 owns the edit")
        assertNotEquals(irHash(plan, chunk3), irHash(editedPlan, chunk3), "chunk 3 prev-cue context changed")
        assertEquals(chunk, chunk0)
    }

    private fun manifestFor(
        key: String,
        vararg names: String,
    ): ChunkCacheManifest {
        val entries =
            names.map { name ->
                val bytes = Files.readAllBytes(temp.resolve(name))
                ResumePngEntry(name = name, sha256 = sha256Hex(bytes), bytes = bytes.size.toLong())
            }
        return chunkManifest(key, baseInputs(), baseFactors(), entries)
    }

    private fun writeSourcePngs(vararg names: String) {
        for (name in names) {
            Files.write(temp.resolve(name), pngBytes(payload = name.encodeToByteArray()))
        }
    }

    @Test
    fun `put then materialize round trips and early cutoff avoids rewrite`() {
        writeSourcePngs("a.png", "b.png")
        val cache = ChunkContentCache(temp.resolve("cas"))
        val manifest = manifestFor("key-one", "a.png", "b.png")

        assertTrue(cache.put(manifest, temp))
        val stored = cache.get("key-one", 1080, 1920)
        assertEquals(manifest, stored)
        assertEquals(false, cache.put(manifest, temp), "valid entry must early-cutoff")

        val target = temp.resolve("materialized")
        val loaded = cache.materialize("key-one", target, 1080, 1920)
        assertEquals(manifest, loaded)
        assertTrue(Files.readAllBytes(target.resolve("a.png")).contentEquals(Files.readAllBytes(temp.resolve("a.png"))))
        assertTrue(Files.readAllBytes(target.resolve("b.png")).contentEquals(Files.readAllBytes(temp.resolve("b.png"))))
    }

    @Test
    fun `corrupted blob is evicted and reported as miss`() {
        writeSourcePngs("a.png")
        val cache = ChunkContentCache(temp.resolve("cas"))
        val manifest = manifestFor("key-one", "a.png")
        cache.put(manifest, temp)
        val blob =
            temp
                .resolve("cas")
                .resolve("blobs")
                .resolve(
                    manifest.pngs
                        .single()
                        .sha256
                        .take(2),
                ).resolve(manifest.pngs.single().sha256)
        val bytes = Files.readAllBytes(blob)
        bytes[40] = (bytes[40].toInt() xor 0xFF).toByte()
        Files.write(blob, bytes)

        assertNull(cache.get("key-one", 1080, 1920))
        assertNull(cache.materialize("key-one", temp.resolve("x"), 1080, 1920))
    }

    @Test
    fun `quota evicts least recently used unpinned chunks`() {
        val cache = ChunkContentCache(temp.resolve("cas"), quotaBytes = 30_000)

        fun putChunk(
            key: String,
            name: String,
            fill: Byte,
        ) {
            Files.write(temp.resolve(name), pngBytes(payload = ByteArray(10_000) { fill }))
            val manifest = manifestFor(key, name)
            assertTrue(cache.put(manifest, temp))
        }
        putChunk("key-old", "old.png", 1)
        putChunk("key-mid", "mid.png", 2)
        val oldManifest =
            temp
                .resolve("cas")
                .resolve("chunks")
                .resolve("ke")
                .resolve("key-old")
                .resolve("manifest.json")
        Files.setLastModifiedTime(
            oldManifest,
            java.nio.file.attribute.FileTime
                .fromMillis(1_000_000L),
        )
        putChunk("key-new", "new.png", 3)

        assertNull(cache.get("key-old", 1080, 1920), "oldest unpinned chunk must be evicted under quota")
        assertTrue(cache.get("key-mid", 1080, 1920) != null)
        assertTrue(cache.get("key-new", 1080, 1920) != null)
    }

    @Test
    fun `pinned chunks survive quota eviction and gc`() {
        val cache = ChunkContentCache(temp.resolve("cas"), quotaBytes = 30_000)

        fun putChunk(
            key: String,
            name: String,
            fill: Byte,
        ) {
            Files.write(temp.resolve(name), pngBytes(payload = ByteArray(10_000) { fill }))
            assertTrue(cache.put(manifestFor(key, name), temp))
        }
        putChunk("key-pinned", "pinned.png", 1)
        cache.pin("key-pinned")
        val pinnedManifest =
            temp
                .resolve("cas")
                .resolve("chunks")
                .resolve("ke")
                .resolve("key-pinned")
                .resolve("manifest.json")
        Files.setLastModifiedTime(
            pinnedManifest,
            java.nio.file.attribute.FileTime
                .fromMillis(1_000_000L),
        )
        putChunk("key-b", "b.png", 2)
        putChunk("key-c", "c.png", 3)

        assertTrue(cache.get("key-pinned", 1080, 1920) != null, "pinned chunk must survive eviction")
        cache.gc(liveKeys = emptySet())
        assertTrue(cache.get("key-pinned", 1080, 1920) != null, "pinned chunk must survive gc")
        assertNull(cache.get("key-b", 1080, 1920))
        cache.unpin("key-pinned")
        cache.gc(liveKeys = emptySet())
        assertNull(cache.get("key-pinned", 1080, 1920), "unpinned chunk is collectable")
    }

    @Test
    fun `gc keeps live manifests and collects their orphan blobs`() {
        writeSourcePngs("live.png", "dead.png")
        val cache = ChunkContentCache(temp.resolve("cas"))
        val live = manifestFor("key-live", "live.png")
        val dead = manifestFor("key-dead", "dead.png")
        cache.put(live, temp)
        cache.put(dead, temp)
        val deadBlob =
            temp
                .resolve("cas")
                .resolve("blobs")
                .resolve(
                    dead.pngs
                        .single()
                        .sha256
                        .take(2),
                ).resolve(dead.pngs.single().sha256)
        assertTrue(Files.isRegularFile(deadBlob))

        cache.gc(liveKeys = setOf("key-live"))

        assertTrue(cache.get("key-live", 1080, 1920) != null)
        assertNull(cache.get("key-dead", 1080, 1920))
        assertFalse(Files.isRegularFile(deadBlob), "orphan blob must be collected")
    }

    @Test
    fun `deleting the whole cache only costs a miss`() {
        writeSourcePngs("a.png")
        val root = temp.resolve("cas")
        val cache = ChunkContentCache(root)
        val manifest = manifestFor("key-one", "a.png")
        assertTrue(cache.put(manifest, temp))
        Files.walk(root).use { stream ->
            stream.sorted(Comparator.reverseOrder()).forEach { Files.deleteIfExists(it) }
        }

        assertNull(cache.get("key-one", 1080, 1920))
        assertTrue(cache.put(manifest, temp), "cache must be usable after wholesale deletion")
        assertTrue(cache.get("key-one", 1080, 1920) != null)
    }
}
