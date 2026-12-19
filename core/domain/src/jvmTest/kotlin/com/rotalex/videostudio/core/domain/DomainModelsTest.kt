package com.rotalex.videostudio.core.domain

import kotlinx.serialization.json.Json
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DomainModelsTest {
    private val json =
        Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
        }

    @Test
    fun `card spec defaults to textless unbounded duration`() {
        val card = CardSpec(id = "host/hook", category = "host")

        assertTrue(card.textSlots.isEmpty())
        assertEquals(0.0, card.minDurationS, 1e-9)
        assertNull(card.maxDurationS)
    }

    @Test
    fun `scene cue defaults to an empty stack`() {
        val cue =
            SceneCue(beatId = "hook", onScreen = "host/hook", onText = "Mira", startFrame = 0, endFrame = 89)

        assertTrue(cue.stack.isEmpty())
        assertEquals(89, cue.endFrame)
    }

    @Test
    fun `scene defaults to empty theme roles and round-trips`() {
        val cue =
            SceneCue(beatId = "hook", onScreen = null, onText = "", startFrame = 0, endFrame = 29)
        val scene =
            Scene(
                slug = "demo-01",
                account = "demo",
                themeAccount = "demo",
                cues = listOf(cue),
            )

        assertTrue(scene.themeRoles.isEmpty())
        assertEquals(scene, json.decodeFromString<Scene>(json.encodeToString(scene)))
    }

    @Test
    fun `script and beat serialize canonical english keys`() {
        val beat =
                Beat(id = "hook", role = "hook", tIn = 0.0, tOut = 3.0, onScreen = "host/hook", onText = "Mira")
            val script =
                Script(
                    style = "direct",
                    account = "demo",
                    duration = 12.5,
                    voiceWpm = 150,
                    topic = "ahorro",
                    beats = listOf(beat),
                )

            val encoded = json.encodeToString(script)

            assertTrue(encoded.contains("\"voice_wpm\":150"), encoded)
            assertTrue(encoded.contains("\"t_in\":0.0"), encoded)
            assertTrue(encoded.contains("\"on_screen\":\"host/hook\""), encoded)
            assertEquals(script, json.decodeFromString<Script>(encoded))
        }

        @Test
        fun `beat defaults are empty and nullable`() {
            val beat =
                Beat()

            assertEquals("", beat.id)
            assertEquals(0.0, beat.tIn, 1e-9)
            assertNull(beat.onScreen)
            assertNull(beat.brollCue)
            assertNull(beat.broll)
        }

        @Test
        fun `studio project draft defaults to no cues`() {
            val draft = StudioProjectDraft(name = "Demo", account = "demo")
            val project = StudioProject(id = "demo", name = "Demo", account = "demo")

            assertTrue(draft.cues.isEmpty())
            assertEquals(project, json.decodeFromString<StudioProject>(json.encodeToString(project)))
        }

        @Test
        fun `frame plan defaults to thirty fps`() {
            val frame =
                FrameSpec(index = 0, t = 0.0, beatId = "hook", onScreen = "host/hook", onText = "Mira")
            val plan =
                FramePlan(
                    slug = "demo-01",
                    durationS = 3.0,
                    totalFrames = 90,
                    hookFrames = 90,
                    frames = listOf(frame),
                )

            assertEquals(30, plan.fps)
            val plannedFrame = plan.frames.single()
            assertTrue(plannedFrame.stack.isEmpty())
        }

        @Test
        fun `frame chunk and caption cue round-trip`() {
            val chunk = FrameChunk(index = 1, startFrame = 90, frameCount = 30)
            val caption = CaptionCue(beatId = "cta", startS = 10.0, endS = 12.5, text = "Guarda esto")

            assertEquals(chunk, json.decodeFromString<FrameChunk>(json.encodeToString(chunk)))
            assertEquals(caption, json.decodeFromString<CaptionCue>(json.encodeToString(caption)))
        }

        @Test
        fun `rendered frame defaults to empty stack`() {
            val frame = RenderedFrame(frameIndex = 5, beatId = null, cardId = null, onText = "")

            assertTrue(frame.stack.isEmpty())
            assertNull(frame.beatId)
        }

        @Test
        fun `beat card params round trip with type discriminator`() {
            val beat =
                Beat(
                id = "hook",
                role = "hook",
                tIn = 0.0,
                tOut = 3.0,
                onScreen = "data/progress-ring",
                onText = "92%",
                cardParams =
                    mapOf(
                    "percent" to CardParamValue.IntValue(68),
                    "label" to CardParamValue.Text("del sueldo registrado"),
                    "values" to CardParamValue.IntList(listOf(1, 2)),
                    "options" to CardParamValue.Pairs(listOf(LabelValue("A", 10))),
                ),
                continuityKey = "run",
            )
        val decoded = json.decodeFromString<Beat>(json.encodeToString(beat))
        assertEquals(beat, decoded)

        val literal =
            """{"id":"hook","card_params":{"percent":{"type":"int","value":68}}}"""
        val literalBeat = json.decodeFromString<Beat>(literal)
        assertEquals(CardParamValue.IntValue(68), literalBeat.cardParams["percent"])
    }

    @Test
    fun `card spec without v2 fields decodes with defaults`() {
        val spec = json.decodeFromString<CardSpec>("""{"id":"data/x","category":"data"}""")
        assertEquals("", spec.description)
        assertEquals(0.0, spec.suggestedDurationS, 1e-9)
        assertTrue(spec.params.isEmpty())
        assertTrue(spec.previewParams.isEmpty())
        assertTrue(!spec.overlaySafe)
    }
}
