package com.rotalex.videostudio.core.engine.render

import com.rotalex.videostudio.core.domain.Beat
import com.rotalex.videostudio.core.domain.FrameChunk
import com.rotalex.videostudio.core.domain.FramePlan
import com.rotalex.videostudio.core.domain.Script
import org.junit.jupiter.api.Test
import java.security.MessageDigest
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Fix-batch §1: chunking must be a pure partitioning of frame
 * indices. Every generated chunk embeds the same full-scene cue
 * context, so exit crossfade, continuity groups and prev/next do
 * not depend on chunk size or boundaries.
 */
class FramesGeneratorChunkInvarianceTest {
    private val generator = FramesGenerator()

    private fun plan(): FramePlan {
        val script =
            Script(
                style = "concept-drop",
                account = "riqueza_mental",
                duration = 12.0,
                topic = "Atención",
                beats =
                    listOf(
                        Beat(
                            id = "veil",
                            role = "Transición",
                            tIn = 0.0,
                            tOut = 4.0,
                            onScreen = "transition/fade-veil",
                            onText = "",
                            voice = "texto",
                        ),
                        Beat(
                            id = "bars",
                            role = "Definición",
                            tIn = 4.0,
                            tOut = 8.0,
                            onScreen = "data/bar-rise",
                            onText = "20, 40",
                            voice = "texto",
                            continuityKey = "run",
                        ),
                        Beat(
                            id = "poll",
                            role = "Definición",
                            tIn = 8.0,
                            tOut = 12.0,
                            onScreen = "narrative/poll-chips",
                            onText = "¿A dónde?",
                            voice = "texto",
                            continuityKey = "run",
                        ),
                    ),
            )
        return FramePlanner().plan(script, slug = "chunk-invariance")
    }

    private fun generate(
        plan: FramePlan,
        startFrame: Int,
        frameCount: Int,
    ): String =
        generator.generate(
            plan = plan,
            chunk = FrameChunk(index = startFrame / 30, startFrame = startFrame, frameCount = frameCount),
            account = "riqueza_mental",
            themeAccount = "riqueza_mental",
        )

    private fun cueBlockHash(content: String): String {
        val cueLines = content.lines().filter { it.contains("SceneCue(beatId") }
        val digest = MessageDigest.getInstance("SHA-256").digest(cueLines.joinToString("\n").encodeToByteArray())
        return digest.joinToString("") { byte -> "%02x".format(byte) }
    }

    @Test
    fun `embedded scene context is identical across chunk sizes`() {
        val plan = plan()
        assertEquals(360, plan.totalFrames)
        val whole = cueBlockHash(generate(plan, startFrame = 0, frameCount = 360))
        val chunk120 = cueBlockHash(generate(plan, startFrame = 120, frameCount = 120))
        val chunk30 = cueBlockHash(generate(plan, startFrame = 150, frameCount = 30))
        assertEquals(whole, chunk120, "120-frame chunk embeds different scene context")
        assertEquals(whole, chunk30, "30-frame chunk embeds different scene context")
    }

    @Test
    fun `fade veil ending on a chunk boundary stays embedded in the next chunk`() {
        val content = generate(plan(), startFrame = 120, frameCount = 120)
        assertTrue(content.contains("beatId = \"veil\""), content)
        assertTrue(content.contains("transition/fade-veil"), content)
        assertTrue(content.contains("startFrame = 0"), content)
        assertTrue(content.contains("endFrame = 119"), content)
    }

    @Test
    fun `continuity mates and prev next stay embedded across boundaries`() {
        val middle = generate(plan(), startFrame = 150, frameCount = 30)
        assertTrue(middle.contains("beatId = \"veil\""), middle)
        assertTrue(middle.contains("beatId = \"bars\""), middle)
        assertTrue(middle.contains("beatId = \"poll\""), middle)
        val last = generate(plan(), startFrame = 270, frameCount = 30)
        assertTrue(last.contains("beatId = \"bars\""), last)
        assertTrue(last.contains("beatId = \"poll\""), last)
    }
}
