package com.rotalex.videostudio.core.engine.render

import com.rotalex.videostudio.core.domain.Beat
import com.rotalex.videostudio.core.domain.Script
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class FramePlannerTest {
    private val planner = FramePlanner()

    private fun beat(
        id: String,
        tIn: Double,
        tOut: Double,
        onScreen: String? = "text/keyword-pop",
        onText: String = id.uppercase(),
        stack: List<String> = emptyList(),
    ): Beat =
        Beat(
            id = id,
            role = id,
            tIn = tIn,
            tOut = tOut,
            onScreen = onScreen,
            stack = stack,
            onText = onText,
            voice = "voz",
        )

    private fun conceptScript(): Script =
        Script(
            style = "concept-drop",
            account = "riqueza_mental",
            duration = 30.0,
            voiceWpm = 155,
            topic = "Atención",
            beats =
                listOf(
                    beat("definicion", 0.0, 2.5, onScreen = "narrative/definition-card"),
                    beat(
                        "porque",
                        2.5,
                        11.266666666666666,
                        onScreen = "text/keyword-pop",
                        onText = "NO ES CAPACIDAD",
                        stack = listOf("emphasis/hand-circle"),
                    ),
                    beat("aplicacion", 11.266666666666666, 19.433333333333334, onScreen = "text/typewriter"),
                    beat("eco", 19.433333333333334, 25.166666666666668, onScreen = "text/quote-card"),
                    beat("cta", 25.166666666666668, 30.0, onScreen = "host/follow-cta"),
                ),
        )

    @Test
    fun `concept windows produce 900 frames with golden beat counts`() {
        val plan = planner.plan(conceptScript(), slug = "concept-drop-mental")

        assertEquals("concept-drop-mental", plan.slug)
        assertEquals(30.0, plan.durationS)
        assertEquals(30, plan.fps)
        assertEquals(900, plan.totalFrames)
        assertEquals(900, plan.frames.size)
        assertEquals(75, plan.hookFrames)
        assertTrue(plan.hookFrames <= 90)

        val counts = plan.frames.groupBy { it.beatId }.mapValues { it.value.size }
        assertEquals(
            mapOf(
                "definicion" to 75,
                "porque" to 263,
                "aplicacion" to 245,
                "eco" to 172,
                "cta" to 145,
            ),
            counts,
        )

        val first = plan.frames.first()
        assertEquals(0, first.index)
        assertEquals(0.0, first.t)
        assertEquals("definicion", first.beatId)

        val porque = plan.frames[75]
        assertEquals("porque", porque.beatId)
        assertEquals(2.5, porque.t)
        assertEquals("text/keyword-pop", porque.onScreen)
        assertEquals("NO ES CAPACIDAD", porque.onText)
        assertEquals(listOf("emphasis/hand-circle"), porque.stack)

        val last = plan.frames.last()
        assertEquals(899, last.index)
        assertEquals(899 / 30.0, last.t)
        assertEquals("cta", last.beatId)
    }

    @Test
    fun `plan is deterministic`() {
        val script = conceptScript()

        assertEquals(
            planner.plan(script, slug = "s"),
            planner.plan(script, slug = "s"),
        )
    }

    @Test
    fun `duration falls back to the last beat end`() {
        val script =
            Script(
                style = "concept-drop",
                beats = listOf(beat("hook", 0.0, 2.0)),
            )

        val plan = planner.plan(script, slug = "s")

        assertEquals(2.0, plan.durationS)
        assertEquals(60, plan.totalFrames)
        assertEquals(60, plan.hookFrames)
    }

    @Test
    fun `empty script produces an empty plan`() {
        val plan = planner.plan(Script(style = "concept-drop"), slug = "s")

        assertEquals(0, plan.totalFrames)
        assertTrue(plan.frames.isEmpty())
        assertEquals(0, plan.hookFrames)
    }

    @Test
    fun `non monotonic beat ends are clamped and the last beat absorbs to the total`() {
        val script =
            Script(
                style = "concept-drop",
                duration = 2.0,
                beats =
                    listOf(
                        beat("b1", 0.0, 1.0),
                        beat("b2", 1.0, 0.5),
                    ),
            )

        val plan = planner.plan(script, slug = "s")

        assertEquals(60, plan.totalFrames)
        assertEquals(60, plan.frames.size)
        assertEquals(30, plan.frames.count { it.beatId == "b1" })
        assertEquals(30, plan.frames.count { it.beatId == "b2" })
    }

    @Test
    fun `frames carry original cue bounds params and continuity`() {
        val script =
            Script(
                style = "concept-drop",
                account = "riqueza_mental",
                duration = 6.0,
                topic = "bounds",
                beats =
                    listOf(
                        beat("uno", 0.0, 2.5),
                        beat("dos", 2.5, 5.0).copy(
                            cardParams =
                                mapOf(
                                    "percent" to
                                        com.rotalex.videostudio.core
                                            .domain
                                            .CardParamValue
                                            .IntValue(68),
                                ),
                            continuityKey = "run",
                        ),
                        beat("uno", 5.0, 6.0),
                    ),
            )
        val boundsPlan = planner.plan(script, slug = "bounds")

        val first = boundsPlan.frames[0]
        assertEquals(0, first.cueStartFrame)
        assertEquals(74, first.cueEndFrame)
        val second = boundsPlan.frames[75]
        assertEquals(75, second.cueStartFrame)
        assertEquals(149, second.cueEndFrame)
        assertEquals(
            mapOf(
                "percent" to
                    com.rotalex.videostudio.core
                        .domain
                        .CardParamValue
                        .IntValue(68),
            ),
            second.cardParams,
        )
        assertEquals("run", second.continuityKey)
        val repeated = boundsPlan.frames[150]
        assertEquals("uno", repeated.beatId)
        assertEquals(150, repeated.cueStartFrame)
        assertEquals(179, repeated.cueEndFrame)
    }
}

class ChunkPlannerTest {
    private val planner = ChunkPlanner()

    @Test
    fun `default chunks of 120 cover 900 frames with a 60 frame tail`() {
        val chunks = planner.plan(900)

        assertEquals(8, chunks.size)
        assertEquals(List(7) { 120 } + 60, chunks.map { it.frameCount })
        assertEquals(listOf(0, 120, 240, 360, 480, 600, 720, 840), chunks.map { it.startFrame })
        assertEquals((0..7).toList(), chunks.map { it.index })
    }

    @Test
    fun `exact multiples produce no tail chunk`() {
        val chunks = planner.plan(240, chunkSize = 240)

        assertEquals(1, chunks.size)
        assertEquals(240, chunks.single().frameCount)
    }

    @Test
    fun `custom chunk size splits the remainder last`() {
        val chunks = planner.plan(130, chunkSize = 60)

        assertEquals(listOf(60, 60, 10), chunks.map { it.frameCount })
    }

    @Test
    fun `zero frames produce no chunks`() {
        assertTrue(planner.plan(0).isEmpty())
    }

    @Test
    fun `chunk sizes outside the range are rejected`() {
        assertFailsWith<IllegalArgumentException> { planner.plan(100, chunkSize = 59) }
        assertFailsWith<IllegalArgumentException> { planner.plan(100, chunkSize = 241) }
        assertFailsWith<IllegalArgumentException> { planner.plan(100, chunkSize = 0) }
    }
}
