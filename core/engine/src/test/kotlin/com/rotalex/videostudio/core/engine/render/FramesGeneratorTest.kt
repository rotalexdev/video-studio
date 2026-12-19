package com.rotalex.videostudio.core.engine.render

import com.rotalex.videostudio.core.domain.Beat
import com.rotalex.videostudio.core.domain.FrameChunk
import com.rotalex.videostudio.core.domain.Script
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import org.junit.jupiter.api.Test

class FramesGeneratorTest {
    private val generator = FramesGenerator()

    private fun script(): Script = Script(
        style = "concept-drop",
        account = "riqueza_mental",
        duration = 4.0,
        voiceWpm = 155,
        topic = "Atención",
        beats = 
            listOf(
                Beat(
                    id = "definicion",
                    role = "Definición",
                    tIn = 0.0,
                    tOut = 2.5,
                    onScreen = "narrative/definition-card",
                    onText = "El \"92%\" cuesta $5\\hoy",
                    voice = "El noventa y dos por ciento abandona antes temprano",
                ),
                Beat(
                    id = "porque",
                    role = "Por qué",
                    tIn = 2.5,
                    tOut = 4.0,
                    onScreen = "text/keyword-pop",
                    stack = listOf("emphasis/hand-circle"),
                    onText = "NO ES CAPACIDAD",
                    voice = "Solo tres de diez",
                ),
            ),
    )

    private fun plan() = FramePlanner().plan(script(), slug = "concept-drop-mental")

    @Test
    fun `generated file carries package imports preview and scene`() {
        val content =
            generator.generate(
                plan = plan(),
                chunk = FrameChunk(index = 0, startFrame = 0, frameCount = 120),
                account = "riqueza_mental",
                themeAccount = "riqueza_mental",
            )

        assertTrue(content.startsWith("package com.rotalex.videostudio.render.generated\n"), content)
        assertTrue(content.contains("import androidx.compose.runtime.Composable"))
        assertTrue(content.contains("@Composable\nprivate fun ChunkPreview"))
        assertTrue(content.contains("import androidx.compose.ui.tooling.preview.Preview"))
        assertTrue(content.contains("import androidx.compose.ui.tooling.preview.PreviewParameter"))
        assertTrue(content.contains("import androidx.compose.ui.tooling.preview.PreviewParameterProvider"))
        assertTrue(content.contains("import com.rotalex.videostudio.render.CardRegistry"))
        assertTrue(content.contains("import com.rotalex.videostudio.render.Scene"))
        assertTrue(content.contains("import com.rotalex.videostudio.render.SceneRenderer"))
        assertTrue(content.contains("class ChunkFramesProvider : PreviewParameterProvider<Int>"))
        assertTrue(content.contains("@Preview(widthDp = 270, heightDp = 480, showBackground = true)"))
        assertTrue(content.contains("(@PreviewParameter(ChunkFramesProvider::class) frameIndex: Int)"))
        assertTrue(content.contains("SceneRenderer.render(scene = chunkScene, frameIndex = frameIndex, registry = CardRegistry)"))
    }

    @Test
    fun `generated scene embeds palette roles in canonical order`() {
        val content =
            generator.generate(
                plan = plan(),
                chunk = FrameChunk(index = 0, startFrame = 0, frameCount = 120),
                account = "riqueza_mental",
                themeAccount = "riqueza_mental",
                themeRoles = 
                    linkedMapOf(
                        "primary" to "#FFB4AC",
                        "surface" to "#271816",
                        "unknown-role" to "#000000",
                    ),
            )

        assertTrue(
            content.contains("themeRoles = mapOf(\"surface\" to \"#271816\", \"primary\" to \"#FFB4AC\")"),
            content,
        )
        assertTrue(!content.contains("unknown-role"), content)
    }

    @Test
    fun `generated scene defaults to empty palette roles`() {
        val content =
            generator.generate(
                plan = plan(),
                chunk = FrameChunk(index = 0, startFrame = 0, frameCount = 120),
                account = "riqueza_mental",
                themeAccount = "riqueza_mental",
            )

        assertTrue(content.contains("themeRoles = mapOf()"), content)
    }

    @Test
    fun `provider yields exactly the chunk frame indices`() {
        val content =
            generator.generate(
                plan = plan(),
                chunk = FrameChunk(index = 0, startFrame = 0, frameCount = 120),
                account = "riqueza_mental",
                themeAccount = "riqueza_mental",
            )

        assertTrue(content.contains("sequenceOf(0, 1, 2,"), content)
        assertTrue(content.contains(", 118, 119)"), content)
    }

    @Test
    fun `scene cues are embedded with escaped literals`() {
        val content =
            generator.generate(
                plan = plan(),
                chunk = FrameChunk(index = 0, startFrame = 0, frameCount = 120),
                account = "riqueza_mental",
                themeAccount = "riqueza_mental",
            )

        assertTrue(content.contains("slug = \"concept-drop-mental\""), content)
        assertTrue(content.contains("account = \"riqueza_mental\""), content)
        assertTrue(content.contains("themeAccount = \"riqueza_mental\""), content)
        assertTrue(
            content.contains(
                """SceneCue(beatId = "definicion", onScreen = "narrative/definition-card", """ +
                    """onText = "El \"92%\" cuesta \$5\\hoy", stack = listOf(), startFrame = 0, endFrame = 74)""",
            ),
            content,
        )
        assertTrue(
            content.contains(
                """SceneCue(beatId = "porque", onScreen = "text/keyword-pop", """ +
                    """onText = "NO ES CAPACIDAD", stack = listOf("emphasis/hand-circle"), startFrame = 75, endFrame = 119)""",
            ),
            content,
        )
    }

    @Test
    fun `generation is deterministic`() {
        val chunk = FrameChunk(index = 0, startFrame = 0, frameCount = 120)

        assertEquals(
            generator.generate(plan(), chunk, "riqueza_mental", "riqueza_mental"),
            generator.generate(plan(), chunk, "riqueza_mental", "riqueza_mental"),
        )
    }

    @Test
    fun `generateAll keys files per chunk directory`() {
        val fullPlan =
            FramePlanner().plan(
                script().copy(duration = 30.0),
                slug = "concept-drop-mental",
            )
        val chunks = ChunkPlanner().plan(fullPlan.totalFrames)

        val files = generator.generateAll(fullPlan, chunks, "riqueza_mental", "riqueza_mental")

        assertEquals(8, files.size)
        assertEquals("chunk-000/Frames.kt", files.keys.first())
        assertEquals("chunk-007/Frames.kt", files.keys.last())
    }

    @Test
    fun `chunk beyond the plan is rejected`() {
        assertFailsWith<IllegalArgumentException> {
            generator.generate(
                plan = plan(),
                chunk = FrameChunk(index = 0, startFrame = 120, frameCount = 10),
                account = "riqueza_mental",
                themeAccount = "riqueza_mental",
            )
        }
    }

    @Test
    fun `split beat emits original cue bounds in later chunk`() {
        val splitScript =
            Script(
                style = "concept-drop",
                account = "riqueza_mental",
                duration = 8.0,
                topic = "Atención",
                beats = 
                    listOf(
                        Beat(
                            id = "definicion",
                            role = "Definición",
                            tIn = 0.0,
                            tOut = 8.0,
                            onScreen = "narrative/definition-card",
                            onText = "El precio",
                            voice = "texto",
                        ),
                    ),
            )
        val splitPlan = FramePlanner().plan(splitScript, slug = "split-beat")
        val content =
            generator.generate(
                plan = splitPlan,
                chunk = FrameChunk(index = 1, startFrame = 120, frameCount = 120),
                account = "riqueza_mental",
                themeAccount = "riqueza_mental",
            )

        // Original bounds, not the chunk slice (120..239): phase must not renormalize.
        assertTrue(content.contains("startFrame = 0,"), content)
        assertTrue(content.contains("endFrame = 239)"), content)
    }

    @Test
    fun `typed params are emitted as mirror literals with imports`() {
        val typedScript =
            script().copy(
                beats = 
                    listOf(
                        Beat(
                            id = "progreso",
                            role = "Definición",
                            tIn = 0.0,
                            tOut = 4.0,
                            onScreen = "data/progress-ring",
                            onText = "92% del sueldo",
                            cardParams = 
                            mapOf(
                                    "percent" to
                                    com.rotalex.videostudio.core
                                        .domain
                                        .CardParamValue
                                        .IntValue(68),
                                    "label" to
                                    com.rotalex.videostudio.core
                                        .domain
                                        .CardParamValue
                                        .Text("del sueldo registrado"),
                                ),
                            continuityKey = "run",
                        ),
                    ),
            )
        val typedPlan = FramePlanner().plan(typedScript, slug = "typed")
        val content =
            generator.generate(
                plan = typedPlan,
                chunk = FrameChunk(index = 0, startFrame = 0, frameCount = 120),
                account = "riqueza_mental",
                themeAccount = "riqueza_mental",
            )

        assertTrue(content.contains("import com.rotalex.videostudio.render.CardParamValue"), content)
        assertTrue(content.contains("CardParamValue(kind = \"int\", intValue = 68)"), content)
        assertTrue(content.contains("CardParamValue(kind = \"text\", textValue = \"del sueldo registrado\")"), content)
        assertTrue(content.contains("continuityKey = \"run\""), content)
    }

    @Test
    fun `legacy plan without bounds emits no new fields`() {
        val legacyFrames = 
            List(120) { index ->
                com.rotalex.videostudio.core.domain.FrameSpec(
                    index = index,
                    t = index / 30.0,
                    beatId = "uno",
                    onScreen = "narrative/definition-card",
                    onText = "El precio",
                )
            }
            val legacyPlan =
                com.rotalex.videostudio.core.domain.FramePlan(
                    slug = "legacy",
                    durationS = 4.0,
                    fps = 30,
                    totalFrames = 120,
                    hookFrames = 120,
                    frames = legacyFrames,
                )
            val content =
                generator.generate(
                    plan = legacyPlan,
                    chunk = FrameChunk(index = 0, startFrame = 0, frameCount = 120),
                    account = "riqueza_mental",
                    themeAccount = "riqueza_mental",
                )

            assertTrue(content.contains("startFrame = 0,"), content)
            assertTrue(content.contains("endFrame = 119)"), content)
            assertTrue(!content.contains("params ="), content)
            assertTrue(!content.contains("fps ="), content)
            assertTrue(!content.contains("continuityKey"), content)
        }

        @Test
        fun `repeated beat id emits one cue per consecutive run`() {
            val repeatedScript =
                Script(
                    style = "concept-drop",
                    account = "riqueza_mental",
                    duration = 3.0,
                    topic = "repeat",
                    beats = 
                    listOf(
                            Beat(
                                id = "uno",
                                role = "r",
                                tIn = 0.0,
                                tOut = 1.0,
                                onScreen = "text/keyword-pop",
                                onText = "A",
                            ),
                            Beat(
                                id = "dos",
                                role = "r",
                                tIn = 1.0,
                                tOut = 2.0,
                                onScreen = "text/keyword-pop",
                                onText = "B",
                            ),
                            Beat(
                                id = "uno",
                                role = "r",
                                tIn = 2.0,
                                tOut = 3.0,
                                onScreen = "text/keyword-pop",
                                onText = "C",
                            ),
                        ),
                )
            val repeatedPlan = FramePlanner().plan(repeatedScript, slug = "repeat")
            val content =
                generator.generate(
                    plan = repeatedPlan,
                    chunk = FrameChunk(index = 0, startFrame = 0, frameCount = 90),
                    account = "riqueza_mental",
                    themeAccount = "riqueza_mental",
                )

            assertEquals(2, content.split("beatId = \"uno\"").size - 1, content)
            assertTrue(content.contains("startFrame = 60,"), content)
        }
    }
