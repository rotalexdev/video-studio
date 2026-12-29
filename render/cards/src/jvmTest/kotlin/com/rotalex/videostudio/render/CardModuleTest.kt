package com.rotalex.videostudio.render

import androidx.compose.ui.graphics.Color
import com.rotalex.videostudio.core.domain.ThemeMeta
import com.rotalex.videostudio.core.domain.ThemeTokens
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class CardModuleTest {

    private val expectedIds = setOf(
        "bg/quiet-stage",
        "camera/slow-push",
        "data/bar-rise",
        "data/counter-roll",
        "data/progress-ring",
        "data/slider-stat",
        "data/sparkline-metric",
        "data/stat-card",
        "data/step-line",
        "data/unit-grid",
        "emphasis/hand-circle",
        "emphasis/highlight-sweep",
        "emphasis/spotlight-dim",
        "emphasis/strike-swap",
        "host/corner-bubble",
        "host/follow-cta",
        "host/lower-third",
        "host/side-panel",
        "narrative/chat-play",
        "narrative/definition-card",
        "narrative/duel-split",
        "narrative/list-pop",
        "narrative/myth-switch",
        "narrative/poll-chips",
        "narrative/quiz-chips",
        "text/banner-tip",
        "text/impact-open",
        "text/keyword-pop",
        "text/quote-card",
        "text/typewriter",
        "text/word-rise",
        "transition/black-slam",
        "transition/color-slam",
        "transition/shape-wipe",
        "transition/theme-flip",
        "bg/gradient-drift",
        "camera/slow-pull",
        "data/gauge-arc",
        "data/compare-race",
        "emphasis/stamp-in",
        "narrative/line-reveal",
        "text/rotating-word",
        "transition/diagonal-wipe",
        "bg/radial-pulse",
        "bg/diagonal-stripes",
        "bg/dot-wave",
        "bg/vignette-breathe",
        "bg/flow-field",
        "bg/liquid-waves",
        "bg/parallax-motes",
        "bg/generative-pattern",
        "bg/metaballs",
        "camera/pan-right",
        "camera/tilt-rise",
        "camera/focus-in",
        "camera/orbit-drift",
        "data/donut-split",
        "data/thermometer",
        "data/ring-ticks",
        "data/area-fill",
        "data/waveform-bars",
        "emphasis/spotlight-ring",
        "emphasis/slash-reveal",
        "emphasis/bracket-focus",
        "emphasis/arrow-drop",
        "emphasis/magnet-words",
        "host/live-badge",
        "host/ticker-strip",
        "host/avatar-intro",
        "host/qr-frame",
        "host/chapter-tag",
        "narrative/timeline-date",
        "narrative/card-stack",
        "narrative/number-sequence",
        "narrative/big-question",
        "narrative/checklist",
        "text/karaoke-fill",
        "text/outline-to-fill",
        "text/slide-words",
        "text/word-scramble",
        "text/center-out",
        "transition/blinds",
        "transition/circle-wipe",
        "transition/split-flip",
        "transition/fade-veil",
        "transition/flip-reveal",
        "text/depth-extrude",
        "narrative/depth-stack",
        "narrative/route-draw",
        "emphasis/back-pop",
    )

    @Test
    fun registryCoversExactlyThe90Cards() {
        assertEquals(expectedIds, CardRegistry.ids)
    }

    @Test
    fun registryIdsMatchEngineSpecs() {
        val engineIds = com.rotalex.videostudio.core.engine.render.CardRegistry.specs
            .map { it.id }
            .toSet()
        assertEquals(engineIds, CardRegistry.ids)
    }

    @Test
    fun paletteFromTokensMapsDarkRoles() {
        val tokens = ThemeTokens(
            meta = ThemeMeta(account = "mentalidad_feroz", seed = "#271816", variant = "tonalSpot"),
            light = mapOf(
                "surface" to "#FFF8F6",
                "on-surface" to "#271816",
                "primary" to "#B3271E",
                "on-primary" to "#FFFFFF",
            ),
            dark = mapOf(
                "surface" to "#271816",
                "on-surface" to "#FFEDEA",
                "on-surface-variant" to "#CDB8B3",
                "primary" to "#FFB4AC",
                "on-primary" to "#690007",
                "surface-container-high" to "#3A2420",
            ),
        )

        val palette = CardPalette.from(tokens, dark = true)

        assertEquals(Color(0xFF271816), palette.bg)
        assertEquals(Color(0xFFFFEDEA), palette.onBg)
        assertEquals(Color(0xFFCDB8B3), palette.muted)
        assertEquals(Color(0xFFFFB4AC), palette.accent)
        assertEquals(Color(0xFF690007), palette.onAccent)
        assertEquals(Color(0xFF3A2420), palette.panel)
    }

    @Test
    fun paletteFromTokensFallsBackPerRole() {
        val tokens = ThemeTokens(
            meta = ThemeMeta(account = "x", seed = "s", variant = "v"),
            light = emptyMap(),
            dark = mapOf("surface" to "#101010"),
        )

        val palette = CardPalette.from(tokens, dark = true)

        assertEquals(Color(0xFF101010), palette.bg)
        assertEquals(CardPalette.Default.onBg, palette.onBg)
        assertEquals(CardPalette.Default.accent, palette.accent)
    }

    @Test
    fun defaultPaletteMatchesTheValidatedSpike() {
        assertEquals(Color(0xFF271816), CardPalette.Default.bg)
        assertEquals(Color(0xFFFFEDEA), CardPalette.Default.onBg)
        assertEquals(Color(0xFFFFB4AC), CardPalette.Default.accent)
        assertEquals(Color(0xFF690007), CardPalette.Default.onAccent)
    }

    @Test
    fun rendererResolvesMainThenStackLayers() {
        val cue = SceneCue(
            beatId = "b1",
            onScreen = "text/impact-open",
            onText = "hola",
            stack = listOf("emphasis/hand-circle", "host/lower-third"),
            startFrame = 0,
            endFrame = 29,
        )
        val scene = Scene(
            slug = "s",
            account = "mentalidad_feroz",
            themeAccount = "mentalidad_feroz",
            cues = listOf(cue),
        )

        val layers = SceneRenderer.layers(scene, frameIndex = 12)

        assertEquals(
            listOf("text/impact-open", "emphasis/hand-circle", "host/lower-third"),
            layers.map { it.onScreen },
        )
        assertTrue(layers.all { it.onText == "hola" && it.beatId == "b1" })
        assertTrue(layers.drop(1).all { it.stack.isEmpty() })
    }

    @Test
    fun rendererLayersEmptyOutsideCuesAndWithoutMainCard() {
        val scene = Scene(
            slug = "s",
            account = "mentalidad_feroz",
            themeAccount = "mentalidad_feroz",
            cues = listOf(
                SceneCue(
                    beatId = "b1",
                    onScreen = null,
                    onText = "",
                    stack = listOf("host/lower-third"),
                    startFrame = 0,
                    endFrame = 29,
                ),
            ),
        )

        assertEquals(emptyList(), SceneRenderer.layers(scene, frameIndex = 12))
        assertEquals(emptyList(), SceneRenderer.layers(scene, frameIndex = 99))
    }

    @Test
    fun paletteFromRolesMapsSubsetAndFallsBackPerRole() {
        val palette = CardPalette.fromRoles(
            mapOf(
                "surface" to "#101010",
                "primary" to "#FFB4AC",
                "on-primary" to "not-a-color",
            ),
        )

        assertEquals(Color(0xFF101010), palette.bg)
        assertEquals(Color(0xFFFFB4AC), palette.accent)
        assertEquals(CardPalette.Default.onAccent, palette.onAccent)
        assertEquals(CardPalette.Default, CardPalette.fromRoles(emptyMap()))
    }

    @Test
    fun paletteFromRolesMapsContainerRoles() {
        val palette = CardPalette.fromRoles(
            mapOf(
                "primary-container" to "#66231E",
                "on-primary-container" to "#FFDAD5",
                "secondary-container" to "#53433F",
                "tertiary-container" to "#5C4033",
                "on-tertiary-container" to "#FFDCC2",
                "surface-container" to "#3A2420",
            ),
        )

        assertEquals(Color(0xFF66231E), palette.primaryContainer)
        assertEquals(Color(0xFFFFDAD5), palette.onPrimaryContainer)
        assertEquals(Color(0xFF53433F), palette.secondaryContainer)
        assertEquals(Color(0xFF5C4033), palette.tertiaryContainer)
        assertEquals(Color(0xFFFFDCC2), palette.onTertiaryContainer)
        assertEquals(Color(0xFF3A2420), palette.surfaceContainer)
        assertEquals(CardPalette.Default.onSecondaryContainer, palette.onSecondaryContainer)
    }

    @Test
    fun animEasingAndSegments() {
        assertEquals(0f, Anim.easeOutCubic(0f))
        assertEquals(1f, Anim.easeOutCubic(1f))
        assertEquals(0.875f, Anim.easeOutCubic(0.5f), 0.001f)
        assertEquals(0.75f, Anim.segment(0.5f, 0.2f, 0.6f), 0.001f)
        assertEquals(0f, Anim.clamp01(-1f))
        assertEquals(1f, Anim.clamp01(2f))
    }

    @Test
    fun cueParamsAreParsedAndStripped() {
        val (clean, params) = CardText.parseParams("hola|params:percent=42;label=aire")

        assertEquals("hola", clean)
        assertEquals("42", params["percent"])
        assertEquals("aire", params["label"])

        val (plain, none) = CardText.parseParams("sin params")
        assertEquals("sin params", plain)
        assertTrue(none.isEmpty())
    }

    @Test
    fun rendererPhaseTracksCueProgress() {
        val scene = Scene(
            slug = "s",
            account = "mentalidad_feroz",
            themeAccount = "mentalidad_feroz",
            cues = listOf(
                SceneCue(
                    beatId = "b1",
                    onScreen = "text/impact-open",
                    onText = "hola",
                    startFrame = 10,
                    endFrame = 39,
                ),
            ),
        )

        assertEquals(0f, SceneRenderer.phaseAt(scene, frameIndex = 99))
        assertEquals(1f, SceneRenderer.phaseAt(scene, frameIndex = 39))
        val first = SceneRenderer.phaseAt(scene, frameIndex = 10)
        assertTrue(first > 0f && first < 0.1f, "phase at cue start was $first")
        val mid = SceneRenderer.phaseAt(scene, frameIndex = 24)
        assertTrue(mid > 0.4f && mid < 0.6f, "phase at cue middle was $mid")
    }

    @Test
    fun cueTextHelpersParseStructuredText() {
        assertEquals(38, CardText.firstPercent("se evapora 38% hoy"))
        assertEquals(null, CardText.firstPercent("sin numeros"))
        assertEquals(listOf("92%", "48"), CardText.numberTokens("el 92% en 48 horas"))
        assertEquals(listOf("izquierda", "derecha"), CardText.pipeParts(" izquierda | derecha "))
        assertEquals("evapora", CardText.longestWord("el 92 se evapora hoy"))
        assertEquals("se hoy", CardText.stripToken("se evapora hoy", "evapora"))
        assertTrue(CardText.pipeParts("sin separador").size == 1)
    }
}
