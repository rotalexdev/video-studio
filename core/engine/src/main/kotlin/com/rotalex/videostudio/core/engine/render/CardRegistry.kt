package com.rotalex.videostudio.core.engine.render

import com.rotalex.videostudio.core.domain.CardParamValue
import com.rotalex.videostudio.core.domain.CardSpec
import com.rotalex.videostudio.core.domain.LabelValue
import com.rotalex.videostudio.core.domain.ParamSpec
import com.rotalex.videostudio.core.domain.ParamType
import com.rotalex.videostudio.core.domain.RenderedFrame
import com.rotalex.videostudio.core.domain.Scene
import com.rotalex.videostudio.core.domain.SceneCue

/**
 * Resolves one frame index of a [Scene] to what is on screen.
 */
fun interface SceneRenderer {
    fun renderFrame(scene: Scene, frameIndex: Int): RenderedFrame
}

/**
 * Pure [SceneRenderer]: the first cue whose frame range contains the
 * index wins; frames outside every cue resolve to no beat/card.
 */
object SimpleSceneRenderer : SceneRenderer {
    override fun renderFrame(scene: Scene, frameIndex: Int): RenderedFrame {
        val cue = scene.cues.firstOrNull { frameIndex in it.startFrame..it.endFrame }
            ?: return RenderedFrame(
                frameIndex = frameIndex,
                beatId = null,
                cardId = null,
                onText = "",
                stack = emptyList(),
            )
        return RenderedFrame(
            frameIndex = frameIndex,
            beatId = cue.beatId,
            cardId = cue.onScreen,
            onText = cue.onText,
            stack = cue.stack,
        )
    }
}

/** Severity of one [ValidationIssue]. */
enum class Severity { ERROR, WARNING }

/**
 * One structured validation finding for a cue. [message] always
 * carries the beat id (`cue <beatId>: ...`) for log readability.
 */
data class ValidationIssue(
    val beatId: String,
    val message: String,
    val severity: Severity,
)

/**
 * The 85-card registry (PLAN §13.9 categories and ids plus the
 * clean-motion additions: gradient drift/pull, gauge, race, stamp,
 * rotating word, line reveal and diagonal wipe, the 37-card
 * expansion across every category, and the 2.5D proof cards:
 * flip reveal, depth extrude and depth stack, plus route-draw
 * and back-pop from the motion-system primitives).
 *
 * `textSlots` marks which cards consume on-screen text today; detailed
 * per-card parameters are refined by the card implementation units
 * porting each cuelib card.
 */
object CardRegistry {
    private fun spec(
        id: String,
        category: String,
        text: Boolean,
        description: String,
        suggestedDurationS: Double,
        previewText: String = "",
        overlaySafe: Boolean = false,
        enterWindowS: Double = 0.0,
        exitWindowS: Double = 0.0,
        minDurationS: Double = 0.0,
        maxDurationS: Double? = null,
        previewParams: Map<String, CardParamValue> = emptyMap(),
        params: List<ParamSpec> = emptyList(),
    ): CardSpec =
        CardSpec(
            id = id,
            category = category,
            textSlots = if (text) listOf("text") else emptyList(),
            minDurationS = minDurationS,
            maxDurationS = maxDurationS,
            description = description,
            suggestedDurationS = suggestedDurationS,
            previewText = previewText,
            previewParams = previewParams,
            params = params,
            overlaySafe = overlaySafe,
            enterWindowS = enterWindowS,
            exitWindowS = exitWindowS,
        )

    val specs: List<CardSpec> = listOf(
        spec(
            id = "bg/quiet-stage",
            category = "bg",
            text = false,
            description = "Static near-empty stage with a faint ring.",
            suggestedDurationS = 3.0,
        ),
        spec(
            id = "bg/gradient-drift",
            category = "bg",
            text = false,
            description = "Slowly drifting gradient background.",
            suggestedDurationS = 3.0,
        ),
        spec(
            id = "bg/radial-pulse",
            category = "bg",
            text = false,
            description = "Pulsing radial glow background.",
            suggestedDurationS = 3.0,
        ),
        spec(
            id = "bg/diagonal-stripes",
            category = "bg",
            text = false,
            description = "Diagonal stripes background.",
            suggestedDurationS = 3.0,
        ),
        spec(
            id = "bg/dot-wave",
            category = "bg",
            text = false,
            description = "Wave of dots background.",
            suggestedDurationS = 3.0,
        ),
        spec(
            id = "bg/vignette-breathe",
            category = "bg",
            text = false,
            description = "Breathing vignette background.",
            suggestedDurationS = 3.0,
        ),
        spec(
            id = "camera/slow-push",
            category = "camera",
            text = false,
            description = "Slow zoom-in push toward the subject.",
            suggestedDurationS = 3.0,
        ),
        spec(
            id = "camera/slow-pull",
            category = "camera",
            text = false,
            description = "Slow zoom-out pull-back reveal.",
            suggestedDurationS = 3.0,
        ),
        spec(
            id = "camera/pan-right",
            category = "camera",
            text = false,
            description = "Slow pan to the right.",
            suggestedDurationS = 3.0,
        ),
        spec(
            id = "camera/tilt-rise",
            category = "camera",
            text = false,
            description = "Slow upward tilt.",
            suggestedDurationS = 3.0,
        ),
        spec(
            id = "camera/focus-in",
            category = "camera",
            text = false,
            description = "Focus-in reveal from blur.",
            suggestedDurationS = 2.5,
        ),
        spec(
            id = "camera/orbit-drift",
            category = "camera",
            text = false,
            description = "Slow orbiting drift.",
            suggestedDurationS = 3.0,
        ),
        spec(
            id = "data/bar-rise",
            category = "data",
            text = true,
            description = "Rising bars for a numeric series.",
            suggestedDurationS = 2.5,
            previewText = "48, 92, 64, 128, 84",
            minDurationS = 1.0,
            maxDurationS = 6.0,
            previewParams = mapOf(
                "values" to CardParamValue.IntList(listOf(48, 92, 64, 128, 84)),
                "label" to CardParamValue.Text("Gasto por semana"),
            ),
            params = listOf(
                ParamSpec(
                    name = "values",
                    type = ParamType.INT_LIST,
                    description = "Bar heights, 2..5 values.",
                    min = 2.0,
                    max = 5.0,
                    itemMin = 0.0,
                    itemMax = 1000.0,
                ),
                ParamSpec(
                    name = "label",
                    type = ParamType.TEXT,
                    description = "Caption above the bars.",
                ),
            ),
        ),
        spec(
            id = "data/counter-roll",
            category = "data",
            text = true,
            description = "Counts a number up with a delta chip.",
            suggestedDurationS = 2.5,
            previewText = "1024",
        ),
        spec(
            id = "data/progress-ring",
            category = "data",
            text = true,
            description = "Circular progress ring with percentage.",
            suggestedDurationS = 2.5,
            previewText = "92% del sueldo registrado",
            minDurationS = 1.0,
            maxDurationS = 6.0,
            previewParams = mapOf(
                "percent" to CardParamValue.IntValue(68),
                "label" to CardParamValue.Text("del sueldo registrado"),
            ),
            params = listOf(
                ParamSpec(
                    name = "percent",
                    type = ParamType.INT,
                    description = "Percentage filled, 0..100.",
                    min = 0.0,
                    max = 100.0,
                ),
                ParamSpec(
                    name = "label",
                    type = ParamType.TEXT,
                    description = "Caption under the ring.",
                ),
            ),
        ),
        spec(
            id = "data/gauge-arc",
            category = "data",
            text = true,
            description = "Arc gauge filling to a percentage.",
            suggestedDurationS = 2.5,
            previewText = "92% del sueldo registrado",
        ),
        spec(
            id = "data/slider-stat",
            category = "data",
            text = true,
            description = "Slider showing a percentage of a goal.",
            suggestedDurationS = 2.5,
            previewText = "32% Ahorro real",
        ),
        spec(
            id = "data/compare-race",
            category = "data",
            text = true,
            description = "Two bars racing to their values.",
            suggestedDurationS = 2.5,
            previewText = "38|27",
        ),
        spec(
            id = "data/sparkline-metric",
            category = "data",
            text = true,
            description = "Sparkline with a headline metric.",
            suggestedDurationS = 2.5,
            previewText = "12, 24, 18, 36, 29",
        ),
        spec(
            id = "data/stat-card",
            category = "data",
            text = true,
            description = "Big stat number with a caption.",
            suggestedDurationS = 2.5,
            previewText = "92%",
        ),
        spec(
            id = "data/step-line",
            category = "data",
            text = true,
            description = "Stepped line chart over a series.",
            suggestedDurationS = 2.5,
            previewText = "10, 20, 15, 30",
        ),
        spec(
            id = "data/unit-grid",
            category = "data",
            text = true,
            description = "Unit grid counting items out of a whole.",
            suggestedDurationS = 3.0,
            previewText = "92 de cada 100",
        ),
        spec(
            id = "data/donut-split",
            category = "data",
            text = true,
            description = "Donut chart split by category shares.",
            suggestedDurationS = 3.0,
            previewText = "Delivery 38|Comida 27|Varios 35",
        ),
        spec(
            id = "data/thermometer",
            category = "data",
            text = true,
            description = "Thermometer filling to a level.",
            suggestedDurationS = 2.5,
            previewText = "72%",
        ),
        spec(
            id = "data/ring-ticks",
            category = "data",
            text = true,
            description = "Ticked ring filling to a percentage.",
            suggestedDurationS = 2.5,
            previewText = "68%",
        ),
        spec(
            id = "data/area-fill",
            category = "data",
            text = true,
            description = "Filled area chart over a series.",
            suggestedDurationS = 2.5,
            previewText = "12, 24, 18, 36, 29",
        ),
        spec(
            id = "data/waveform-bars",
            category = "data",
            text = true,
            description = "Waveform-style bars for a series.",
            suggestedDurationS = 2.5,
            previewText = "40, 80, 55, 95, 70",
        ),
        spec(
            id = "emphasis/hand-circle",
            category = "emphasis",
            text = true,
            description = "Hand-drawn circle emphasizing a word.",
            suggestedDurationS = 2.0,
            previewText = "evapora",
            overlaySafe = true,
        ),
        spec(
            id = "emphasis/highlight-sweep",
            category = "emphasis",
            text = true,
            description = "Marker highlight sweeps over a word.",
            suggestedDurationS = 2.0,
            previewText = "evapora",
            overlaySafe = true,
        ),
        spec(
            id = "emphasis/spotlight-dim",
            category = "emphasis",
            text = false,
            description = "Dims everything outside a spotlight.",
            suggestedDurationS = 2.0,
            overlaySafe = true,
        ),
        spec(
            id = "emphasis/stamp-in",
            category = "emphasis",
            text = true,
            description = "A stamp slams in over the content.",
            suggestedDurationS = 2.0,
            previewText = "SIN REGISTRO",
            overlaySafe = true,
        ),
        spec(
            id = "emphasis/strike-swap",
            category = "emphasis",
            text = true,
            description = "A word is struck through and swapped.",
            suggestedDurationS = 2.5,
            previewText = "antes|después",
            overlaySafe = true,
        ),
        spec(
            id = "emphasis/spotlight-ring",
            category = "emphasis",
            text = true,
            description = "A ring of light spotlights a word.",
            suggestedDurationS = 2.0,
            previewText = "evapora",
            overlaySafe = true,
        ),
        spec(
            id = "emphasis/slash-reveal",
            category = "emphasis",
            text = true,
            description = "A slash reveals the emphasized word.",
            suggestedDurationS = 2.0,
            previewText = "evapora",
            overlaySafe = true,
        ),
        spec(
            id = "emphasis/bracket-focus",
            category = "emphasis",
            text = true,
            description = "Corner brackets focus on a word.",
            suggestedDurationS = 2.0,
            previewText = "evapora",
            overlaySafe = true,
        ),
        spec(
            id = "emphasis/arrow-drop",
            category = "emphasis",
            text = true,
            description = "An arrow drops to point at a word.",
            suggestedDurationS = 2.0,
            previewText = "esto",
            overlaySafe = true,
        ),
        spec(
            id = "emphasis/magnet-words",
            category = "emphasis",
            text = true,
            description = "Words are pulled together magnetically.",
            suggestedDurationS = 2.5,
            previewText = "se evapora solo",
            overlaySafe = true,
        ),
        spec(
            id = "emphasis/back-pop",
            category = "emphasis",
            text = true,
            description = "Hero word pops in with overshoot.",
            suggestedDurationS = 2.0,
            previewText = "evapora",
            overlaySafe = true,
        ),
        spec(
            id = "host/corner-bubble",
            category = "host",
            text = true,
            description = "Speech bubble anchored in a corner.",
            suggestedDurationS = 3.0,
            previewText = "aviso",
            overlaySafe = true,
        ),
        spec(
            id = "host/follow-cta",
            category = "host",
            text = true,
            description = "Follow call-to-action banner.",
            suggestedDurationS = 3.0,
            previewText = "Seguime",
        ),
        spec(
            id = "host/lower-third",
            category = "host",
            text = true,
            description = "Lower-third name and role banner.",
            suggestedDurationS = 3.0,
            previewText = "Mentalidad Feroz",
            overlaySafe = true,
        ),
        spec(
            id = "host/side-panel",
            category = "host",
            text = true,
            description = "Side panel with a supporting stat.",
            suggestedDurationS = 3.0,
            previewText = "El registro diario",
            overlaySafe = true,
        ),
        spec(
            id = "host/live-badge",
            category = "host",
            text = true,
            description = "Live badge chip.",
            suggestedDurationS = 2.5,
            previewText = "EN VIVO",
        ),
        spec(
            id = "host/ticker-strip",
            category = "host",
            text = true,
            description = "Scrolling ticker strip.",
            suggestedDurationS = 4.0,
            previewText = "sin registro",
        ),
        spec(
            id = "host/avatar-intro",
            category = "host",
            text = true,
            description = "Avatar introduction card.",
            suggestedDurationS = 3.0,
            previewText = "Mentalidad Feroz",
        ),
        spec(
            id = "host/qr-frame",
            category = "host",
            text = true,
            description = "QR code frame call-to-action.",
            suggestedDurationS = 3.0,
            previewText = "escaneá y registrá",
        ),
        spec(
            id = "host/chapter-tag",
            category = "host",
            text = true,
            description = "Chapter number tag.",
            suggestedDurationS = 3.0,
            previewText = "Capítulo 2",
        ),
        spec(
            id = "narrative/chat-play",
            category = "narrative",
            text = true,
            description = "Chat-message exchange.",
            suggestedDurationS = 3.0,
            previewText = "¿En qué se va?|En delivery",
        ),
        spec(
            id = "narrative/definition-card",
            category = "narrative",
            text = true,
            description = "Definition card with term and explanation.",
            suggestedDurationS = 3.0,
            previewText = "Fuga diaria|Lo que sale sin que lo notes",
        ),
        spec(
            id = "narrative/duel-split",
            category = "narrative",
            text = true,
            description = "Two opposing sides split the screen.",
            suggestedDurationS = 3.0,
            previewText = "Delivery|Comida",
        ),
        spec(
            id = "narrative/list-pop",
            category = "narrative",
            text = true,
            description = "List items pop in sequence.",
            suggestedDurationS = 3.0,
            previewText = "registrar|medir|cortar",
        ),
        spec(
            id = "narrative/line-reveal",
            category = "narrative",
            text = true,
            description = "A line of text is revealed.",
            suggestedDurationS = 3.0,
            previewText = "El sueldo se evapora",
        ),
        spec(
            id = "narrative/myth-switch",
            category = "narrative",
            text = true,
            description = "Myth struck through and replaced by truth.",
            suggestedDurationS = 3.5,
            previewText = "Si ganás más, se resuelve solo|Si registrás, lo ves y lo cortás",
        ),
        spec(
            id = "narrative/poll-chips",
            category = "narrative",
            text = true,
            description = "Poll options with percentage chips.",
            suggestedDurationS = 3.0,
            previewText = "¿A dónde se va tu plata?|Delivery 38|Comida 27",
            minDurationS = 1.0,
            maxDurationS = 10.0,
            previewParams = mapOf(
                "title" to CardParamValue.Text("¿A dónde se va tu plata?"),
                "options" to CardParamValue.Pairs(
                    listOf(
                        LabelValue("Delivery", 38),
                        LabelValue("Comida", 27),
                        LabelValue("Varios", 35),
                    ),
                ),
            ),
            params = listOf(
                ParamSpec(
                    name = "title",
                    type = ParamType.TEXT,
                    description = "Poll question.",
                ),
                ParamSpec(
                    name = "options",
                    type = ParamType.PAIRS,
                    description = "Options with percentage values, 2..4.",
                    min = 2.0,
                    max = 4.0,
                ),
            ),
        ),
        spec(
            id = "narrative/quiz-chips",
            category = "narrative",
            text = true,
            description = "Quiz options with one correct answer.",
            suggestedDurationS = 3.5,
            previewText = "¿Qué es la fuga diaria?|Gasto hormiga|Sueldo bajo|La tarjeta",
        ),
        spec(
            id = "narrative/timeline-date",
            category = "narrative",
            text = true,
            description = "Date placed on a timeline.",
            suggestedDurationS = 3.0,
            previewText = "Enero 2026",
        ),
        spec(
            id = "narrative/card-stack",
            category = "narrative",
            text = true,
            description = "Stacked cards fan out.",
            suggestedDurationS = 3.0,
            previewText = "Registro|Análisis|Acción",
        ),
        spec(
            id = "narrative/number-sequence",
            category = "narrative",
            text = true,
            description = "Numbers count in sequence.",
            suggestedDurationS = 3.0,
            previewText = "1|2|3",
        ),
        spec(
            id = "narrative/big-question",
            category = "narrative",
            text = true,
            description = "Oversized question statement.",
            suggestedDurationS = 3.5,
            previewText = "¿A dónde se va el 92%?",
        ),
        spec(
            id = "narrative/checklist",
            category = "narrative",
            text = true,
            description = "Checklist items check off in order.",
            suggestedDurationS = 3.5,
            previewText = "Registrar el gasto|Medir la fuga|Cortar suscripciones",
        ),
        spec(
            id = "narrative/depth-stack",
            category = "narrative",
            text = true,
            description = "Cards stacked in 2.5D depth.",
            suggestedDurationS = 3.0,
            previewText = "Registro|Análisis|Acción",
        ),
        spec(
            id = "narrative/route-draw",
            category = "narrative",
            text = true,
            description = "A route is drawn across the stage.",
            suggestedDurationS = 3.5,
            previewText = "El recorrido del gasto",
        ),
        spec(
            id = "text/banner-tip",
            category = "text",
            text = true,
            description = "Tip banner with a short sentence.",
            suggestedDurationS = 2.5,
            previewText = "Pagá la tarjeta antes del vencimiento",
        ),
        spec(
            id = "text/impact-open",
            category = "text",
            text = true,
            description = "Impact opening statement.",
            suggestedDurationS = 2.5,
            previewText = "El 92 se evapora en 48 horas",
        ),
        spec(
            id = "text/keyword-pop",
            category = "text",
            text = true,
            description = "Keyword highlighted inside a sentence.",
            suggestedDurationS = 2.5,
            previewText = "El 92% se evapora",
            minDurationS = 0.5,
            maxDurationS = 6.0,
            previewParams = mapOf(
                "keyword" to CardParamValue.Text("evapora"),
                "context" to CardParamValue.Text("El 92% se"),
            ),
            params = listOf(
                ParamSpec(
                    name = "keyword",
                    type = ParamType.TEXT,
                    required = true,
                    description = "Highlighted keyword.",
                ),
                ParamSpec(
                    name = "context",
                    type = ParamType.TEXT,
                    description = "Text around the keyword.",
                ),
            ),
        ),
        spec(
            id = "text/quote-card",
            category = "text",
            text = true,
            description = "Quote card with attribution.",
            suggestedDurationS = 3.5,
            previewText = "No es falta de ingreso. Es fuga sin registro.|Mentalidad Feroz",
        ),
        spec(
            id = "text/typewriter",
            category = "text",
            text = true,
            description = "Typewriter text reveal.",
            suggestedDurationS = 3.5,
            previewText = "92% del sueldo sale sin dejar rastro",
        ),
        spec(
            id = "text/word-rise",
            category = "text",
            text = true,
            description = "Words rise in sequence.",
            suggestedDurationS = 2.5,
            previewText = "evapora",
        ),
        spec(
            id = "text/rotating-word",
            category = "text",
            text = true,
            description = "A word rotates through alternatives.",
            suggestedDurationS = 2.5,
            previewText = "evapora",
        ),
        spec(
            id = "text/karaoke-fill",
            category = "text",
            text = true,
            description = "Karaoke-style word fill.",
            suggestedDurationS = 3.0,
            previewText = "registrar todo el gasto",
        ),
        spec(
            id = "text/outline-to-fill",
            category = "text",
            text = true,
            description = "Outlined word fills with color.",
            suggestedDurationS = 2.5,
            previewText = "evapora",
        ),
        spec(
            id = "text/slide-words",
            category = "text",
            text = true,
            description = "Words slide in from the side.",
            suggestedDurationS = 2.5,
            previewText = "se evapora solo",
        ),
        spec(
            id = "text/word-scramble",
            category = "text",
            text = true,
            description = "Letters scramble into a word.",
            suggestedDurationS = 2.5,
            previewText = "evapora",
        ),
        spec(
            id = "text/center-out",
            category = "text",
            text = true,
            description = "Word expands from the center out.",
            suggestedDurationS = 2.5,
            previewText = "evapora",
        ),
        spec(
            id = "text/depth-extrude",
            category = "text",
            text = true,
            description = "Word extrudes in 2.5D depth.",
            suggestedDurationS = 2.5,
            previewText = "evapora",
        ),
        spec(
            id = "transition/black-slam",
            category = "transition",
            text = false,
            description = "Black slam cut transition.",
            suggestedDurationS = 1.5,
        ),
        spec(
            id = "transition/color-slam",
            category = "transition",
            text = false,
            description = "Color slam transition.",
            suggestedDurationS = 1.5,
        ),
        spec(
            id = "transition/shape-wipe",
            category = "transition",
            text = false,
            description = "Shape wipe transition.",
            suggestedDurationS = 1.5,
        ),
        spec(
            id = "transition/theme-flip",
            category = "transition",
            text = false,
            description = "Theme flip transition.",
            suggestedDurationS = 1.5,
        ),
        spec(
            id = "transition/diagonal-wipe",
            category = "transition",
            text = false,
            description = "Diagonal wipe transition.",
            suggestedDurationS = 1.5,
        ),
        spec(
            id = "transition/blinds",
            category = "transition",
            text = false,
            description = "Blinds transition.",
            suggestedDurationS = 1.5,
        ),
        spec(
            id = "transition/circle-wipe",
            category = "transition",
            text = false,
            description = "Circular wipe transition.",
            suggestedDurationS = 1.5,
        ),
        spec(
            id = "transition/split-flip",
            category = "transition",
            text = false,
            description = "Split flip transition.",
            suggestedDurationS = 1.5,
        ),
        spec(
            id = "transition/fade-veil",
            category = "transition",
            text = false,
            description = "A veil sweeps across the stage.",
            suggestedDurationS = 2.0,
            exitWindowS = 0.3,
        ),
        spec(
            id = "transition/flip-reveal",
            category = "transition",
            text = true,
            description = "Card flips over to reveal a value.",
            suggestedDurationS = 2.5,
            previewText = "¿La respuesta?|92%|del sueldo registrado",
            minDurationS = 0.8,
            maxDurationS = 6.0,
            previewParams = mapOf(
                "front" to CardParamValue.Text("¿La respuesta?"),
                "back" to CardParamValue.Text("92%"),
            ),
            params = listOf(
                ParamSpec(
                    name = "front",
                    type = ParamType.TEXT,
                    description = "Front face label.",
                ),
                ParamSpec(
                    name = "back",
                    type = ParamType.TEXT,
                    description = "Back face value (for example 92%).",
                ),
            ),
        ),
    )

    private val byId: Map<String, CardSpec> = specs.associateBy { it.id }

    fun find(id: String): CardSpec? = byId[id]

    fun validateScene(scene: Scene): List<String> =
        validateSceneStructured(scene)
            .filter { it.severity == Severity.ERROR }
            .map { it.message }

    fun validateCue(cue: SceneCue): List<String> =
        validateCueStructured(cue)
            .filter { it.severity == Severity.ERROR }
            .map { it.message }

    /** Structured validation of a whole scene, with planned cue durations. */
    fun validateSceneStructured(scene: Scene): List<ValidationIssue> =
        scene.cues.flatMap { cue ->
            val fps = if (scene.fps > 0) scene.fps else DEFAULT_FPS
            val durationS = (cue.endFrame - cue.startFrame + 1).toDouble() / fps.toDouble()
            validateCueStructured(cue, durationS)
        }

    /**
     * Structured validation of one cue (§4.6). [durationS] enables
     * duration checks; null (legacy callers) skips them. Every
     * issue message names the beat.
     */
    fun validateCueStructured(
        cue: SceneCue,
        durationS: Double? = null,
    ): List<ValidationIssue> {
        val issues = mutableListOf<ValidationIssue>()
        val onScreen = cue.onScreen
        if (onScreen == null) {
            issues += issue(cue, Severity.ERROR, "no onScreen card")
        } else {
            val spec = find(onScreen)
            if (spec == null) {
                issues += issue(cue, Severity.ERROR, "unknown card $onScreen")
            } else {
                if (spec.textSlots.isNotEmpty() && cue.onText.isBlank() && cue.cardParams.isEmpty()) {
                    issues += issue(cue, Severity.ERROR, "card $onScreen requires text")
                }
                issues += typedParamIssues(cue, spec)
                issues += legacyParamIssues(cue, spec)
                issues += durationIssues(cue, spec, durationS)
            }
        }
        for (entry in cue.stack) {
            val stackSpec = find(entry)
            if (stackSpec == null) {
                issues += issue(cue, Severity.ERROR, "unknown stack card $entry")
            } else if (!stackSpec.overlaySafe) {
                issues += issue(
                    cue,
                    Severity.WARNING,
                    "stack card $entry is not overlay-safe (treated as opaque)",
                )
            }
        }
        return issues
    }

    private fun issue(
        cue: SceneCue,
        severity: Severity,
        detail: String,
    ): ValidationIssue = ValidationIssue(cue.beatId, "cue ${cue.beatId}: $detail", severity)

    private fun typedParamIssues(
        cue: SceneCue,
        spec: CardSpec,
    ): List<ValidationIssue> {
        if (spec.params.isEmpty()) {
            return if (cue.cardParams.isEmpty()) {
                emptyList()
            } else {
                listOf(
                    issue(
                        cue,
                        Severity.WARNING,
                        "typed params ${cue.cardParams.keys} on schema-less card ${spec.id} are ignored by dispatch",
                    ),
                )
            }
        }
        val issues = mutableListOf<ValidationIssue>()
        val declared = spec.params.associateBy { it.name }
        for ((name, value) in cue.cardParams) {
            val paramSpec = declared[name]
            if (paramSpec == null) {
                issues += issue(cue, Severity.ERROR, "unknown typed param '$name' for card ${spec.id}")
            } else {
                issues += typedValueIssues(cue, spec, paramSpec, value)
            }
        }
        if (cue.cardParams.isNotEmpty()) {
            for (paramSpec in spec.params) {
                if (paramSpec.required && paramSpec.name !in cue.cardParams) {
                    issues += issue(
                        cue,
                        Severity.ERROR,
                        "missing required typed param '${paramSpec.name}' for card ${spec.id}",
                    )
                }
            }
        }
        return issues
    }

    private fun typedValueIssues(
        cue: SceneCue,
        spec: CardSpec,
        paramSpec: ParamSpec,
        value: CardParamValue,
    ): List<ValidationIssue> {
        val actualType = paramTypeOf(value)
        if (actualType != paramSpec.type) {
            return listOf(
                issue(
                    cue,
                    Severity.ERROR,
                    "param '${paramSpec.name}' for card ${spec.id} has type $actualType, expected ${paramSpec.type}",
                ),
            )
        }
        val issues = mutableListOf<ValidationIssue>()
        when (value) {
            is CardParamValue.Text ->
                checkTextValue(cue, spec, paramSpec, value.value)?.let { issues += it }
            is CardParamValue.IntValue ->
                checkNumericValue(cue, spec, paramSpec, value.value.toDouble())?.let { issues += it }
            is CardParamValue.FloatValue ->
                checkNumericValue(cue, spec, paramSpec, value.value.toDouble())?.let { issues += it }
            is CardParamValue.BoolValue -> Unit
            is CardParamValue.TextList ->
                checkCountValue(cue, spec, paramSpec, value.value.size)?.let { issues += it }
            is CardParamValue.IntList -> {
                checkCountValue(cue, spec, paramSpec, value.value.size)?.let { issues += it }
                for (item in value.value) {
                    checkItemValue(cue, spec, paramSpec, item.toDouble())?.let { issues += it }
                }
            }
            is CardParamValue.Pairs ->
                checkCountValue(cue, spec, paramSpec, value.value.size)?.let { issues += it }
        }
        return issues
    }

    private fun paramTypeOf(value: CardParamValue): ParamType = when (value) {
        is CardParamValue.Text -> ParamType.TEXT
        is CardParamValue.IntValue -> ParamType.INT
        is CardParamValue.FloatValue -> ParamType.FLOAT
        is CardParamValue.BoolValue -> ParamType.BOOL
        is CardParamValue.TextList -> ParamType.TEXT_LIST
        is CardParamValue.IntList -> ParamType.INT_LIST
        is CardParamValue.Pairs -> ParamType.PAIRS
    }

    private fun checkTextValue(
        cue: SceneCue,
        spec: CardSpec,
        paramSpec: ParamSpec,
        text: String,
    ): ValidationIssue? {
        if (paramSpec.allowedValues.isNotEmpty() && text !in paramSpec.allowedValues) {
            return issue(
                cue,
                Severity.ERROR,
                "param '${paramSpec.name}' for card ${spec.id} is '$text', not in ${paramSpec.allowedValues}",
            )
        }
        return null
    }

    private fun checkNumericValue(
        cue: SceneCue,
        spec: CardSpec,
        paramSpec: ParamSpec,
        number: Double,
    ): ValidationIssue? {
        val minBound = paramSpec.min
        val maxBound = paramSpec.max
        val belowMin = minBound != null && number < minBound
        val aboveMax = maxBound != null && number > maxBound
        return if (belowMin || aboveMax) {
            issue(
                cue,
                Severity.ERROR,
                "param '${paramSpec.name}' for card ${spec.id} is $number, " +
                    "outside [${paramSpec.min}, ${paramSpec.max}]",
            )
        } else {
            null
        }
    }

    private fun checkCountValue(
        cue: SceneCue,
        spec: CardSpec,
        paramSpec: ParamSpec,
        count: Int,
    ): ValidationIssue? {
        val minBound = paramSpec.min
        val maxBound = paramSpec.max
        val belowMin = minBound != null && count.toDouble() < minBound
        val aboveMax = maxBound != null && count.toDouble() > maxBound
        return if (belowMin || aboveMax) {
            issue(
                cue,
                Severity.ERROR,
                "param '${paramSpec.name}' for card ${spec.id} has $count items, " +
                    "outside [${paramSpec.min}, ${paramSpec.max}]",
            )
        } else {
            null
        }
    }

    private fun checkItemValue(
        cue: SceneCue,
        spec: CardSpec,
        paramSpec: ParamSpec,
        item: Double,
    ): ValidationIssue? {
        val minBound = paramSpec.itemMin
        val maxBound = paramSpec.itemMax
        val belowMin = minBound != null && item < minBound
        val aboveMax = maxBound != null && item > maxBound
        return if (belowMin || aboveMax) {
            issue(
                cue,
                Severity.ERROR,
                "param '${paramSpec.name}' for card ${spec.id} has item $item, " +
                    "outside [${paramSpec.itemMin}, ${paramSpec.itemMax}]",
            )
        } else {
            null
        }
    }

    /**
     * Unknown legacy `|params:` keys are warnings, never errors
     * (§4.6): known keys are every key dispatch reads today
     * ([LEGACY_PARAM_KEYS]) plus declared schema names.
     */
    private fun legacyParamIssues(
        cue: SceneCue,
        spec: CardSpec,
    ): List<ValidationIssue> {
        val declared = spec.params.map { it.name }.toSet()
        return legacyParamKeys(cue.onText)
            .filter { it !in LEGACY_PARAM_KEYS && it !in declared }
            .map { key ->
                issue(cue, Severity.WARNING, "unknown legacy param '$key' for card ${spec.id} (tolerated)")
            }
    }

    private fun legacyParamKeys(text: String): List<String> {
        val markerIndex = text.lastIndexOf("|params:")
        if (markerIndex < 0) {
            return emptyList()
        }
        val tail = text.substring(markerIndex + "|params:".length)
        return tail.split(';').mapNotNull { part ->
            val equals = part.indexOf('=')
            if (equals <= 0) null else part.substring(0, equals).trim().ifEmpty { null }
        }
    }

    private fun durationIssues(
        cue: SceneCue,
        spec: CardSpec,
        durationS: Double?,
    ): List<ValidationIssue> {
        if (durationS == null) {
            return emptyList()
        }
        val issues = mutableListOf<ValidationIssue>()
        if (spec.minDurationS > 0.0 && durationS < spec.minDurationS) {
            issues += issue(
                cue,
                Severity.ERROR,
                "card ${spec.id} duration ${durationS}s below minimum ${spec.minDurationS}s",
            )
        }
        val maxDuration = spec.maxDurationS
        if (maxDuration != null && durationS > maxDuration) {
            issues += issue(
                cue,
                Severity.ERROR,
                "card ${spec.id} duration ${durationS}s above maximum ${spec.maxDurationS}s",
            )
        }
        if (spec.suggestedDurationS > 0.0) {
            val low = spec.suggestedDurationS * SUGGESTED_LOW_FACTOR
            val high = spec.suggestedDurationS * SUGGESTED_HIGH_FACTOR
            if (durationS < low || durationS > high) {
                issues += issue(
                    cue,
                    Severity.WARNING,
                    "card ${spec.id} duration ${durationS}s far from suggested ${spec.suggestedDurationS}s",
                )
            }
        }
        return issues
    }

    private const val DEFAULT_FPS: Int = 30
    private const val SUGGESTED_LOW_FACTOR: Double = 0.5
    private const val SUGGESTED_HIGH_FACTOR: Double = 2.0

    /** Every legacy `|params:` key the render dispatch reads today. */
    private val LEGACY_PARAM_KEYS: Set<String> = setOf(
        "a", "aLabel", "after", "author", "b", "bLabel", "before", "body",
        "button", "content", "correct", "current", "date", "definition",
        "delta", "filled", "footer", "front", "initials", "items", "label",
        "labels", "leftTitle", "leftValue", "lines", "name", "new", "options",
        "percent", "points", "reply", "rightTitle", "rightValue", "role",
        "seed", "sublabel", "term", "tip", "title", "total", "truth", "value",
        "values", "word", "words",
    )
}
