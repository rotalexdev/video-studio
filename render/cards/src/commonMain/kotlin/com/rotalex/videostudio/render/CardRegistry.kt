package com.rotalex.videostudio.render

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp

/**
 * Render-side metadata (§4.4): only what frame-time rendering
 * needs — opt-in enter/exit windows and stack safety. Descriptions
 * and parameter schemas live engine-side; a parity test pins render
 * metadata windows to the engine specs.
 */
data class CardMeta(
    val enterWindowS: Float = 0f,
    val exitWindowS: Float = 0f,
    val overlaySafe: Boolean = false,
)

/**
 * Maps each of the 90 card ids (§13.9) to its `@Composable`.
 *
 * Dispatch reads parameters from the cue's `onText`: structured text
 * uses `|` segments (and `:` inside a segment); plain text falls back
 * to percent/number tokens and the validated spike preview data.
 * A trailing `|params:key=value;...` segment overrides per-card
 * parameters; unknown keys are ignored.
 * Unknown ids throw — a failing card is never silenced (§13.5).
 * Stacked cards are drawn by `SceneRenderer` as layers above the
 * main card, in cue order.
 */

object CardRegistry {
    val ids: Set<String> =
        setOf(
            "bg/quiet-stage",
            "bg/gradient-drift",
            "camera/slow-push",
            "camera/slow-pull",
            "data/bar-rise",
            "data/counter-roll",
            "data/progress-ring",
            "data/gauge-arc",
            "data/slider-stat",
            "data/compare-race",
            "data/sparkline-metric",
            "data/stat-card",
            "data/step-line",
            "data/unit-grid",
            "emphasis/hand-circle",
            "emphasis/highlight-sweep",
            "emphasis/spotlight-dim",
            "emphasis/stamp-in",
            "emphasis/strike-swap",
            "host/corner-bubble",
            "host/follow-cta",
            "host/lower-third",
            "host/side-panel",
            "narrative/chat-play",
            "narrative/definition-card",
            "narrative/duel-split",
            "narrative/list-pop",
            "narrative/line-reveal",
            "narrative/myth-switch",
            "narrative/poll-chips",
            "narrative/quiz-chips",
            "text/banner-tip",
            "text/impact-open",
            "text/keyword-pop",
            "text/quote-card",
            "text/typewriter",
            "text/word-rise",
            "text/rotating-word",
            "transition/black-slam",
            "transition/color-slam",
            "transition/shape-wipe",
            "transition/theme-flip",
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

    private const val EXIT_PROOF_CARD_ID: String = "transition/fade-veil"
    private const val PROOF_EXIT_WINDOW_S: Float = 0.3f

    /** Cards whose dispatch honors the `overlay` layer flag today. */
    private val OVERLAY_SAFE_IDS: Set<String> =
        setOf(
            "emphasis/hand-circle",
            "emphasis/highlight-sweep",
            "emphasis/stamp-in",
            "emphasis/spotlight-dim",
            "emphasis/strike-swap",
            "host/corner-bubble",
            "host/lower-third",
            "host/side-panel",
            "emphasis/spotlight-ring",
            "emphasis/slash-reveal",
            "emphasis/bracket-focus",
            "emphasis/arrow-drop",
            "emphasis/magnet-words",
            "emphasis/back-pop",
        )

    val metadata: Map<String, CardMeta> =
        ids.associateWith { id ->
            CardMeta(
                enterWindowS = 0f,
                exitWindowS = if (id == EXIT_PROOF_CARD_ID) PROOF_EXIT_WINDOW_S else 0f,
                overlaySafe = id in OVERLAY_SAFE_IDS,
            )
        }

    // 90-branch dispatch table: length/complexity are inherent to the
    // registry shape (previously carried in the detekt baseline).
    @Suppress("LongMethod", "CyclomaticComplexMethod", "LongParameterList")
    @Composable
    fun Card(
        cue: SceneCue,
        palette: CardPalette = CardPalette.Default,
        account: String = "",
        phase: Float = 1f,
        overlay: Boolean = false,
        timing: CueTiming = CueTiming.Preview,
    ) {
        val (text, params) = CardText.parseParams(cue.onText)
        // Warm seed/noise bindings on the first card of a render
        // process: resolving them inside bg/flow-field's first
        // evaluation can exceed the interpreter's per-chunk budget.
        // Pure call, result discarded; no visual effect.
        Noise.permTable(0L)
        // Fixed design size (270x480dp): fillMaxSize here
        // forwards unbounded height from scrollable parents
        // (editor preview) into the card subtree and crashes
        // measure (Android logcat + desktop render test).
        Box(
            modifier =
                Modifier
                    .size(270.dp, 480.dp)
                    .graphicsLayer {
                        val enter =
                            if ((metadata[cue.onScreen]?.enterWindowS ?: 0f) > 0f) {
                                Anim.easeOutCubic(timing.enterProgress)
                            } else {
                                Anim.easeOutCubic(Anim.segment(phase, 0f, 0.25f))
                            }
                        alpha = enter
                        translationY = (1f - enter) * 24.dp.toPx()
                    },
        ) {
            when (cue.onScreen) {
                "bg/quiet-stage" -> {
                    QuietStageCard(palette = palette, phase = phase)
                }

                "bg/gradient-drift" -> {
                    GradientDriftCard(palette = palette, phase = phase)
                }

                "camera/slow-push" -> {
                    val token = CardText.numberTokens(text).firstOrNull()
                    SlowPushCard(
                        value = token ?: "92%",
                        label =
                            params["label"] ?: token
                                ?.let { CardText.stripToken(text, it) }
                                ?.ifBlank { "zoom lento" }
                                ?: text.ifBlank { "zoom lento" },
                        palette = palette,
                        phase = phase,
                    )
                }

                "camera/slow-pull" -> {
                    val token = CardText.numberTokens(text).firstOrNull()
                    val stripped = token?.let { CardText.stripToken(text, it) }
                    val labelText =
                        params["label"] ?: stripped?.ifBlank { "zoom lento" } ?: text.ifBlank { "zoom lento" }
                    SlowPullCard(value = token ?: "92%", label = labelText, palette = palette, phase = phase)
                }

                "data/bar-rise" -> {
                    // Typed-first resolution inlined: plain-function String
                    // returns degrade in the pinned interpreter (probe13).
                    val typedValues =
                        when (cue.params["values"]?.kind) {
                            "ints" -> cue.params["values"]?.intList
                            else -> null
                        }
                    val typedLabel =
                        when (cue.params["label"]?.kind) {
                            "text" -> cue.params["label"]?.textValue?.takeIf { it.isNotEmpty() }
                            else -> null
                        }
                    val parsed =
                        CardText
                            .numberTokens(text)
                            .mapNotNull { numberValue(it) }
                            .map { it.coerceIn(12, 180) }
                            .take(5)
                    val fromParams = params["values"]?.split(",")?.mapNotNull { it.trim().toIntOrNull() }
                    val values =
                        typedValues?.takeIf { it.size >= 2 }
                            ?: fromParams?.takeIf { it.size >= 2 }
                            ?: if (parsed.size >= 2) parsed else listOf(48, 92, 64, 128, 84)
                    BarRiseCard(
                        values = values,
                        palette = palette,
                        phase = phase,
                        label = typedLabel ?: params["label"]?.takeIf { it.isNotEmpty() } ?: "",
                        timing = timing,
                    )
                }

                "data/counter-roll" -> {
                    val token = CardText.numberTokens(text).firstOrNull() ?: "1.024"
                    CounterRollCard(
                        value = token,
                        label =
                            params["label"]
                                ?: CardText.stripToken(text, token).ifBlank { "se fueron sin registro" },
                        delta =
                            params["delta"]
                                ?: Regex("""\+\d+%[^|]*""").find(text)?.value?.trim() ?: "+38% este mes",
                        palette = palette,
                        phase = phase,
                    )
                }

                "data/progress-ring" -> {
                    val typedPercent =
                        when (cue.params["percent"]?.kind) {
                            "int" -> cue.params["percent"]?.intValue
                            else -> null
                        }
                    val typedLabel =
                        when (cue.params["label"]?.kind) {
                            "text" -> cue.params["label"]?.textValue?.takeIf { it.isNotEmpty() }
                            else -> null
                        }
                    val percent =
                        typedPercent
                            ?: params["percent"]?.toIntOrNull() ?: CardText.firstPercent(text) ?: 68
                    val percentToken = CardText.firstPercentToken(text)
                    ProgressRingCard(
                        percent = percent,
                        label =
                            typedLabel
                                ?: params["label"]?.takeIf { it.isNotEmpty() }
                                ?: percentToken
                                    ?.let { CardText.stripToken(text, it) }
                                    ?.ifBlank { "del sueldo registrado" }
                                ?: text.ifBlank { "del sueldo registrado" },
                        palette = palette,
                        phase = phase,
                        timing = timing,
                    )
                }

                "data/gauge-arc" -> {
                    val percent = params["percent"]?.toIntOrNull() ?: CardText.firstPercent(text) ?: 68
                    val percentToken = CardText.firstPercentToken(text)
                    val stripped = percentToken?.let { CardText.stripToken(text, it) }
                    val labelText =
                        params["label"] ?: stripped?.ifBlank { "del sueldo registrado" }
                            ?: text.ifBlank { "del sueldo registrado" }
                    GaugeArcCard(percent = percent, label = labelText, palette = palette, phase = phase)
                }

                "data/slider-stat" -> {
                    val percent = params["percent"]?.toIntOrNull() ?: CardText.firstPercent(text) ?: 32
                    val percentToken = CardText.firstPercentToken(text)
                    SliderStatCard(
                        label =
                            percentToken
                                ?.let { CardText.stripToken(text, it) }
                                ?.ifBlank { "Ahorro real" }
                                ?: text.ifBlank { "Ahorro real" },
                        value = "$percent%",
                        filledFraction = percent / 100f,
                        palette = palette,
                        phase = phase,
                    )
                }

                "data/compare-race" -> {
                    val percentMatches = Regex("""(\d{1,3})\s*%""").findAll(text)
                    val percents = percentMatches.mapNotNull { it.groupValues[1].toIntOrNull() }.toList()
                    val parts = CardText.pipeParts(text)
                    CompareRaceCard(
                        sideA =
                            RaceSide(
                                label = params["aLabel"] ?: parts.getOrElse(0) { "Antes" },
                                value = params["a"]?.toIntOrNull() ?: percents.getOrElse(0) { 72 },
                            ),
                        sideB =
                            RaceSide(
                                label = params["bLabel"] ?: parts.getOrElse(1) { "Después" },
                                value = params["b"]?.toIntOrNull() ?: percents.getOrElse(1) { 38 },
                            ),
                        palette = palette,
                        phase = phase,
                    )
                }

                "data/sparkline-metric" -> {
                    val tokens = CardText.numberTokens(text)
                    val valueToken = tokens.firstOrNull()
                    val value =
                        params["value"] ?: valueToken?.let {
                            if (text.contains('$') && !it.startsWith("$")) "$" + it else it
                        } ?: "$18.400"
                    val numeric = tokens.drop(1).mapNotNull { numberValue(it) }
                    val points =
                        if (numeric.size >= 2) {
                            val max = (numeric.maxOrNull() ?: 1).coerceAtLeast(1)
                            numeric.map { (it * 100 / max).coerceIn(0, 100) }
                        } else {
                            listOf(22, 38, 34, 56, 48, 72, 64, 88)
                        }
                    SparklineMetricCard(
                        value = value,
                        label =
                            valueToken
                                ?.let { CardText.stripToken(text, it) }
                                ?.ifBlank { "fuga semanal" }
                                ?: text.ifBlank { "fuga semanal" },
                        points =
                            params["points"]
                                ?.split(",")
                                ?.mapNotNull { it.trim().toIntOrNull() }
                                ?.takeIf { it.size >= 2 } ?: points,
                        palette = palette,
                        phase = phase,
                    )
                }

                "data/stat-card" -> {
                    val parts = CardText.pipeParts(text)
                    if (parts.size >= 2) {
                        StatCard(value = params["value"] ?: parts[0], label = params["label"] ?: parts[1], palette = palette, phase = phase)
                    } else {
                        val token =
                            CardText.firstPercentToken(text)
                                ?: CardText.numberTokens(text).firstOrNull()
                                ?: "92%"
                        StatCard(
                            value = params["value"] ?: token,
                            label =
                                params["label"] ?: CardText
                                    .stripToken(text, token)
                                    .ifBlank { text.ifBlank { "se evapora en 48 horas" } },
                            palette = palette,
                            phase = phase,
                        )
                    }
                }

                "data/step-line" -> {
                    val piped = CardText.pipeParts(text)
                    val fromCommas = text.split(',').map { it.trim() }.filter { it.isNotEmpty() }
                    val steps =
                        when {
                            piped.size > 1 -> piped
                            fromCommas.size > 1 -> fromCommas
                            else -> listOf("Alta", "Plan", "Fondo", "Meta")
                        }.take(4)
                    val currentParam = params["current"]?.toIntOrNull()
                    val currentIndex = (currentParam ?: steps.size / 2).coerceIn(0, steps.lastIndex)
                    StepLineCard(steps = steps, currentIndex = currentIndex, palette = palette, phase = phase)
                }

                "data/unit-grid" -> {
                    val fraction = Regex("""(\d+)\s*/\s*(\d+)""").find(text)
                    val numbers =
                        CardText
                            .numberTokens(text)
                            .mapNotNull { numberValue(it) }
                    var filled = 9
                    var total = 12
                    if (fraction != null) {
                        filled = fraction.groupValues[1].toIntOrNull() ?: filled
                        total = fraction.groupValues[2].toIntOrNull() ?: total
                    } else if (numbers.size >= 2) {
                        filled = numbers[0]
                        total = numbers[1]
                    }
                    filled = params["filled"]?.toIntOrNull() ?: filled
                    total = params["total"]?.toIntOrNull() ?: total
                    total = total.coerceAtLeast(1)
                    filled = filled.coerceIn(0, total)
                    var labelText = text
                    if (fraction != null) {
                        labelText = CardText.stripToken(labelText, fraction.value)
                    } else {
                        CardText.numberTokens(text).forEach { labelText = CardText.stripToken(labelText, it) }
                    }
                    UnitGridCard(
                        filled = filled,
                        total = total,
                        label = labelText.ifBlank { "semanas con registro" },
                        palette = palette,
                        phase = phase,
                    )
                }

                "emphasis/hand-circle" -> {
                    val circled = CardText.longestWord(text).ifBlank { "falta" }
                    HandCircleCard(
                        context = CardText.stripToken(text, circled).ifBlank { "El dinero no" },
                        circled = circled,
                        palette = palette,
                        phase = phase,
                        overlay = overlay,
                    )
                }

                "emphasis/highlight-sweep" -> {
                    val highlight = CardText.longestWord(text)
                    val index = if (highlight.isBlank()) -1 else text.indexOf(highlight)
                    if (index >= 0) {
                        HighlightSweepCard(
                            before = text.substring(0, index),
                            highlight = highlight,
                            after = text.substring(index + highlight.length),
                            palette = palette,
                            phase = phase,
                            overlay = overlay,
                        )
                    } else {
                        HighlightSweepCard(
                            before = "El problema no es el ingreso: es la ",
                            highlight = "fuga",
                            after = " diaria.",
                            palette = palette,
                            phase = phase,
                        )
                    }
                }

                "emphasis/stamp-in" -> {
                    StampInCard(
                        text = text.ifBlank { "sin registro" },
                        palette = palette,
                        phase = phase,
                        overlay = overlay,
                    )
                }

                "emphasis/spotlight-dim" -> {
                    SpotlightDimCard(
                        text = text.ifBlank { "esto es lo que se escapa" },
                        palette = palette,
                        phase = phase,
                        overlay = overlay,
                    )
                }

                "emphasis/strike-swap" -> {
                    val parts =
                        text
                            .split(Regex("""\s*(→|->|\|)\s*"""))
                            .map { it.trim() }
                            .filter { it.isNotEmpty() }
                    StrikeSwapCard(
                        oldText = parts.getOrElse(0) { "falta ingreso" },
                        newText = params["new"] ?: parts.getOrElse(1) { "falta registro" },
                        palette = palette,
                        phase = phase,
                        overlay = overlay,
                    )
                }

                "host/corner-bubble" -> {
                    CornerBubbleCard(
                        content = CardText.numberTokens(text).firstOrNull() ?: "92%",
                        bubble = text.ifBlank { "se evapora en 48 horas" },
                        palette = palette,
                        phase = phase,
                        overlay = overlay,
                    )
                }

                "host/follow-cta" -> {
                    val parts = CardText.pipeParts(text)
                    FollowCtaCard(
                        text = parts.getOrElse(0) { text }.ifBlank { "Elegí un número y registralo hoy" },
                        button = params["button"] ?: parts.getOrElse(1) { "Seguí la cuenta" },
                        palette = palette,
                        phase = phase,
                    )
                }

                "host/lower-third" -> {
                    val parts = CardText.pipeParts(text)
                    LowerThirdCard(
                        content = CardText.numberTokens(text).firstOrNull() ?: "92%",
                        name = params["name"] ?: parts.getOrElse(0) { account.ifBlank { "Mentalidad Feroz" } },
                        role = params["role"] ?: parts.getOrElse(1) { "Creador" },
                        palette = palette,
                        phase = phase,
                        overlay = overlay,
                    )
                }

                "host/side-panel" -> {
                    val token = CardText.numberTokens(text).firstOrNull()
                    val content = token ?: "92%"
                    val rest = token?.let { CardText.stripToken(text, it) } ?: text
                    val title: String
                    val body: String
                    if (rest.contains(':')) {
                        val pair = CardText.splitPair(rest)
                        title = pair.first.ifBlank { "La fuga" }
                        body = pair.second.ifBlank { "El dinero se va en gastos que nadie anota." }
                    } else {
                        title = "La fuga"
                        body = rest.ifBlank { "El dinero se va en gastos que nadie anota." }
                    }
                    SidePanelCard(
                        content = params["content"] ?: content,
                        title = params["title"] ?: title,
                        body = params["body"] ?: body,
                        palette = palette,
                        phase = phase,
                        overlay = overlay,
                    )
                }

                "narrative/chat-play" -> {
                    val parts = CardText.sentenceParts(text)
                    ChatPlayCard(
                        userText = parts.getOrElse(0) { "¿Por qué nunca llego a fin de mes?" },
                        replyText = params["reply"] ?: parts.getOrElse(1) { "Porque no registrás la fuga diaria." },
                        palette = palette,
                        phase = phase,
                    )
                }

                "narrative/definition-card" -> {
                    val segment = CardText.pipeParts(text).firstOrNull() ?: text
                    val pair = CardText.splitPair(segment)
                    DefinitionCard(
                        term = params["term"] ?: pair.first.ifBlank { "fuga diaria" },
                        definition =
                            params["definition"] ?: pair.second.ifBlank {
                                "El dinero que sale en gastos chicos, todos los días, sin dejar registro."
                            },
                        palette = palette,
                        phase = phase,
                    )
                }

                "narrative/duel-split" -> {
                    val parts = CardText.pipeParts(text)
                    val left = CardText.splitPair(parts.getOrElse(0) { "Sin registro: gastar" })
                    val right = CardText.splitPair(parts.getOrElse(1) { "Con registro: elegir" })
                    DuelSplitCard(
                        leftTitle = params["leftTitle"] ?: left.first.ifBlank { "Sin registro" },
                        leftValue = params["leftValue"] ?: left.second.ifBlank { "gastar" },
                        rightTitle = params["rightTitle"] ?: right.first.ifBlank { "Con registro" },
                        rightValue = params["rightValue"] ?: right.second.ifBlank { "elegir" },
                        palette = palette,
                        phase = phase,
                    )
                }

                "narrative/line-reveal" -> {
                    val piped = CardText.pipeParts(text)
                    val lines =
                        params["lines"]
                            ?.split(",")
                            ?.map { it.trim() }
                            ?.filter { it.isNotEmpty() }
                            ?.take(4)
                            ?.takeIf { it.isNotEmpty() }
                            ?: piped.take(4).ifEmpty { listOf("No es falta", "de ingreso.", "Es fuga.") }
                    LineRevealCard(lines = lines, palette = palette, phase = phase)
                }

                "narrative/list-pop" -> {
                    val parts = CardText.pipeParts(text)
                    val title = params["title"] ?: if (parts.size > 1) parts[0] else "Cerrá la fuga"
                    val itemsRaw = if (parts.size > 1) parts.drop(1).joinToString(";") else text
                    val items =
                        itemsRaw
                            .split(';', '\n')
                            .map { it.trim() }
                            .filter { it.isNotEmpty() }
                            .ifEmpty { listOf("Anotá cada gasto", "Clasificá por semana", "Revisá la fuga") }
                            .take(4)
                    ListPopCard(title = title, items = items, palette = palette, phase = phase)
                }

                "narrative/myth-switch" -> {
                    val parts = CardText.pipeParts(text)
                    MythSwitchCard(
                        myth = parts.getOrElse(0) { text }.ifBlank { "Si ganás más, se resuelve solo" },
                        truth = params["truth"] ?: parts.getOrElse(1) { "Si registrás, lo ves y lo cortás" },
                        palette = palette,
                        phase = phase,
                    )
                }

                "narrative/poll-chips" -> {
                    val typedTitle =
                        when (cue.params["title"]?.kind) {
                            "text" -> cue.params["title"]?.textValue?.takeIf { it.isNotEmpty() }
                            else -> null
                        }
                    val typedOptions =
                        when (cue.params["options"]?.kind) {
                            "pairs" -> {
                                val pairs = mutableListOf<Pair<String, Int>>()
                                val labels = cue.params["options"]?.pairLabels ?: emptyList()
                                val values = cue.params["options"]?.pairValues ?: emptyList()
                                for (index in 0 until minOf(labels.size, values.size)) {
                                    pairs += labels[index] to values[index]
                                }
                                pairs.takeIf { it.isNotEmpty() }
                            }

                            else -> {
                                null
                            }
                        }
                    val parts = CardText.pipeParts(text)
                    val question =
                        typedTitle
                            ?: params["title"]?.takeIf { it.isNotEmpty() }
                            ?: parts.getOrElse(0) { text }.ifBlank { "¿A dónde se va tu plata?" }
                    val parsed =
                        parts.drop(1).mapNotNull { segment ->
                            val pair = CardText.splitPair(segment)
                            val percent =
                                CardText.firstPercent(pair.second)
                                    ?: pair.second
                                        .removeSuffix("%")
                                        .trim()
                                        .toIntOrNull()
                            if (pair.first.isBlank() || percent == null) null else pair.first to percent
                        }
                    val fromParams =
                        params["options"]
                            ?.split(",")
                            ?.mapNotNull { segment ->
                                val pair = CardText.splitPair(segment)
                                val pct =
                                    CardText.firstPercent(pair.second)
                                        ?: pair.second
                                            .removeSuffix("%")
                                            .trim()
                                            .toIntOrNull()
                                if (pair.first.isBlank() || pct == null) null else pair.first to pct
                            }?.takeIf { it.isNotEmpty() }
                    val options =
                        typedOptions
                            ?: fromParams ?: parsed.ifEmpty {
                            listOf("Delivery" to 38, "Comida" to 27, "Varios" to 35)
                        }
                    PollChipsCard(
                        question = question,
                        options = options,
                        palette = palette,
                        phase = phase,
                        timing = timing,
                    )
                }

                "narrative/quiz-chips" -> {
                    val parts = CardText.pipeParts(text)
                    val question = parts.getOrElse(0) { text }.ifBlank { "¿Qué es la fuga diaria?" }
                    val parsed =
                        parts
                            .drop(1)
                            .flatMap { it.split(';') }
                            .map { it.trim() }
                            .filter { it.isNotEmpty() }
                            .take(4)
                    val fromParams =
                        params["options"]
                            ?.split(",")
                            ?.map { it.trim() }
                            ?.filter { it.isNotEmpty() }
                            ?.take(4)
                            ?.takeIf { it.isNotEmpty() }
                    val options =
                        fromParams ?: parsed.ifEmpty {
                            listOf("Gasto hormiga", "Sueldo bajo", "La tarjeta", "La suerte")
                        }
                    QuizChipsCard(
                        question = question,
                        options = options,
                        correctIndex = params["correct"]?.toIntOrNull() ?: 0,
                        palette = palette,
                        phase = phase,
                    )
                }

                "text/banner-tip" -> {
                    BannerTipCard(
                        tip = params["tip"] ?: text.ifBlank { "Pagá la tarjeta antes del vencimiento" },
                        palette = palette,
                        phase = phase,
                    )
                }

                "text/impact-open" -> {
                    ImpactOpenCard(
                        text = text.ifBlank { "El 92 se evapora en 48 horas" },
                        palette = palette,
                        phase = phase,
                    )
                }

                "text/keyword-pop" -> {
                    val typedKeyword =
                        when (cue.params["keyword"]?.kind) {
                            "text" -> cue.params["keyword"]?.textValue?.takeIf { it.isNotEmpty() }
                            else -> null
                        }
                    val typedContext =
                        when (cue.params["context"]?.kind) {
                            "text" -> cue.params["context"]?.textValue?.takeIf { it.isNotEmpty() }
                            else -> null
                        }
                    val keyword =
                        typedKeyword
                            ?: params["keyword"]?.takeIf { it.isNotEmpty() }
                            ?: CardText.longestWord(text).ifBlank { "evapora" }
                    KeywordPopCard(
                        keyword = keyword,
                        context =
                            typedContext
                                ?: params["context"]?.takeIf { it.isNotEmpty() }
                                ?: CardText.stripToken(text, keyword).ifBlank { "El 92% se" },
                        footer = params["footer"] ?: "en 48 horas",
                        palette = palette,
                        phase = phase,
                        timing = timing,
                    )
                }

                "text/quote-card" -> {
                    val parts = CardText.pipeParts(text)
                    QuoteCardCard(
                        quote =
                            parts
                                .getOrElse(0) { text }
                                .ifBlank { "No es falta de ingreso. Es fuga sin registro." },
                        author = params["author"] ?: parts.getOrElse(1) { account.ifBlank { "Mentalidad Feroz" } },
                        palette = palette,
                        phase = phase,
                    )
                }

                "text/typewriter" -> {
                    TypewriterCard(
                        text = text.ifBlank { "92% del sueldo sale sin dejar rastro" },
                        palette = palette,
                        phase = phase,
                    )
                }

                "text/word-rise" -> {
                    val piped = CardText.pipeParts(text)
                    val fromCommas = text.split(',').map { it.trim() }.filter { it.isNotEmpty() }
                    val words =
                        when {
                            piped.size > 1 -> piped
                            fromCommas.size > 1 -> fromCommas
                            text.isNotBlank() -> listOf(text)
                            else -> listOf("El dinero", "no falta", "se escapa")
                        }.take(4)
                    WordRiseCard(words = words, palette = palette, phase = phase)
                }

                "text/rotating-word" -> {
                    val parts = CardText.pipeParts(text)
                    RotatingWordCard(
                        before = params["before"] ?: parts.firstOrNull().orEmpty(),
                        words =
                            params["words"]?.split(",")?.map { it.trim() }?.filter { it.isNotEmpty() }
                                ?: if (parts.size > 2) {
                                    parts.subList(1, parts.size - 1)
                                } else {
                                    listOf("evapora", "desaparece", "se esfuma")
                                },
                        after = params["after"] ?: if (parts.size > 2) parts.last() else "",
                        palette = palette,
                        phase = phase,
                    )
                }

                "transition/black-slam" -> {
                    BlackSlamCard(palette = palette, phase = phase)
                }

                "transition/color-slam" -> {
                    ColorSlamCard(palette = palette, phase = phase)
                }

                "transition/shape-wipe" -> {
                    ShapeWipeCard(palette = palette, phase = phase)
                }

                "transition/theme-flip" -> {
                    ThemeFlipCard(palette = palette, phase = phase)
                }

                "transition/diagonal-wipe" -> {
                    DiagonalWipeCard(palette = palette, phase = phase)
                }

                null -> {
                    QuietStageCard(palette = palette, phase = phase)
                }

                "bg/radial-pulse" -> {
                    RadialPulseCard(palette = palette, phase = phase)
                }

                "bg/diagonal-stripes" -> {
                    DiagonalStripesCard(palette = palette, phase = phase)
                }

                "bg/dot-wave" -> {
                    DotWaveCard(palette = palette, phase = phase)
                }

                "bg/vignette-breathe" -> {
                    VignetteBreatheCard(palette = palette, phase = phase)
                }

                "bg/flow-field" -> {
                    val typedSeed =
                        when (cue.params["seed"]?.kind) {
                            "int" -> cue.params["seed"]?.intValue?.toLong()
                            else -> null
                        }
                    val typedDensity =
                        when (cue.params["density"]?.kind) {
                            "int" -> cue.params["density"]?.intValue
                            else -> null
                        }
                    val typedScale =
                        when (cue.params["scale"]?.kind) {
                            "float" -> cue.params["scale"]?.floatValue
                            else -> null
                        }
                    val typedSpeed =
                        when (cue.params["speed"]?.kind) {
                            "float" -> cue.params["speed"]?.floatValue
                            else -> null
                        }
                    FlowFieldCard(
                        params =
                            FlowFieldParams(
                                seed = typedSeed ?: params["seed"]?.toLongOrNull() ?: FlowField.DEFAULT_SEED,
                                density =
                                    (typedDensity ?: params["density"]?.toIntOrNull() ?: FlowField.DEFAULT_DENSITY)
                                        .coerceIn(0, FlowField.MAX_PARTICLES),
                                scale =
                                    (typedScale ?: params["scale"]?.toFloatOrNull() ?: FlowField.DEFAULT_SCALE)
                                        .coerceIn(FlowField.MIN_SCALE, FlowField.MAX_SCALE),
                                speed =
                                    (typedSpeed ?: params["speed"]?.toFloatOrNull() ?: FlowField.DEFAULT_SPEED)
                                        .coerceIn(FlowField.MIN_SPEED, FlowField.MAX_SPEED),
                            ),
                        palette = palette,
                        phase = phase,
                    )
                }

                "bg/liquid-waves" -> {
                    val typedSeed =
                        when (cue.params["seed"]?.kind) {
                            "int" -> cue.params["seed"]?.intValue?.toLong()
                            else -> null
                        }
                    val typedLevel =
                        when (cue.params["level"]?.kind) {
                            "float" -> cue.params["level"]?.floatValue
                            else -> null
                        }
                    val typedLayers =
                        when (cue.params["layers"]?.kind) {
                            "int" -> cue.params["layers"]?.intValue
                            else -> null
                        }
                    val typedSpeed =
                        when (cue.params["speed"]?.kind) {
                            "float" -> cue.params["speed"]?.floatValue
                            else -> null
                        }
                    val typedAmplitude =
                        when (cue.params["amplitude"]?.kind) {
                            "float" -> cue.params["amplitude"]?.floatValue
                            else -> null
                        }
                    LiquidWavesCard(
                        params =
                            LiquidParams(
                                seed = typedSeed ?: params["seed"]?.toLongOrNull() ?: LiquidWaves.DEFAULT_SEED,
                                level =
                                    (typedLevel ?: params["level"]?.toFloatOrNull() ?: LiquidWaves.DEFAULT_LEVEL)
                                        .coerceIn(LiquidWaves.MIN_LEVEL, LiquidWaves.MAX_LEVEL),
                                layers =
                                    (typedLayers ?: params["layers"]?.toIntOrNull() ?: LiquidWaves.DEFAULT_LAYERS)
                                        .coerceIn(1, LiquidWaves.MAX_LAYERS),
                                speed =
                                    (typedSpeed ?: params["speed"]?.toFloatOrNull() ?: LiquidWaves.DEFAULT_SPEED)
                                        .coerceIn(LiquidWaves.MIN_SPEED, LiquidWaves.MAX_SPEED),
                                amplitude =
                                    (
                                        typedAmplitude ?: params["amplitude"]?.toFloatOrNull()
                                            ?: LiquidWaves.DEFAULT_AMPLITUDE
                                    ).coerceIn(LiquidWaves.MIN_AMPLITUDE, LiquidWaves.MAX_AMPLITUDE),
                            ),
                        palette = palette,
                        phase = phase,
                    )
                }

                "bg/parallax-motes" -> {
                    val typedSeed =
                        when (cue.params["seed"]?.kind) {
                            "int" -> cue.params["seed"]?.intValue?.toLong()
                            else -> null
                        }
                    val typedLayers =
                        when (cue.params["layers"]?.kind) {
                            "int" -> cue.params["layers"]?.intValue
                            else -> null
                        }
                    val typedMotes =
                        when (cue.params["motes"]?.kind) {
                            "int" -> cue.params["motes"]?.intValue
                            else -> null
                        }
                    val typedDrift =
                        when (cue.params["drift"]?.kind) {
                            "float" -> cue.params["drift"]?.floatValue
                            else -> null
                        }
                    val typedSpeed =
                        when (cue.params["speed"]?.kind) {
                            "float" -> cue.params["speed"]?.floatValue
                            else -> null
                        }
                    ParallaxMotesCard(
                        params =
                            ParallaxParams(
                                seed = typedSeed ?: params["seed"]?.toLongOrNull() ?: ParallaxMotes.DEFAULT_SEED,
                                layers =
                                    (typedLayers ?: params["layers"]?.toIntOrNull() ?: ParallaxMotes.DEFAULT_LAYERS)
                                        .coerceIn(1, ParallaxMotes.MAX_LAYERS),
                                motes =
                                    (typedMotes ?: params["motes"]?.toIntOrNull() ?: ParallaxMotes.DEFAULT_MOTES)
                                        .coerceIn(0, ParallaxMotes.MAX_MOTES),
                                drift =
                                    (typedDrift ?: params["drift"]?.toFloatOrNull() ?: ParallaxMotes.DEFAULT_DRIFT)
                                        .coerceIn(ParallaxMotes.MIN_DRIFT, ParallaxMotes.MAX_DRIFT),
                                speed =
                                    (typedSpeed ?: params["speed"]?.toFloatOrNull() ?: ParallaxMotes.DEFAULT_SPEED)
                                        .coerceIn(ParallaxMotes.MIN_SPEED, ParallaxMotes.MAX_SPEED),
                            ),
                        palette = palette,
                        phase = phase,
                    )
                }

                "bg/generative-pattern" -> {
                    val typedSeed =
                        when (cue.params["seed"]?.kind) {
                            "int" -> cue.params["seed"]?.intValue?.toLong()
                            else -> null
                        }
                    val typedMode =
                        when (cue.params["mode"]?.kind) {
                            "text" -> cue.params["mode"]?.textValue?.takeIf { it.isNotEmpty() }
                            else -> null
                        }
                    val typedDensity =
                        when (cue.params["density"]?.kind) {
                            "int" -> cue.params["density"]?.intValue
                            else -> null
                        }
                    val typedSpeed =
                        when (cue.params["speed"]?.kind) {
                            "float" -> cue.params["speed"]?.floatValue
                            else -> null
                        }
                    val typedSteps =
                        when (cue.params["steps"]?.kind) {
                            "int" -> cue.params["steps"]?.intValue
                            else -> null
                        }
                    val legacySpeed = params["speed"]?.toFloatOrNull()?.takeIf { it.isFinite() }
                    GenerativePatternCard(
                        params =
                            GenerativeParams(
                                seed =
                                    (
                                        typedSeed ?: params["seed"]?.toLongOrNull()
                                            ?: GenerativePattern.DEFAULT_SEED
                                    ).coerceIn(0L, GenerativePattern.MAX_SEED),
                                mode =
                                    GenerativeMode.fromWire(typedMode ?: params["mode"])
                                        ?: GenerativePattern.DEFAULT_MODE,
                                density =
                                    (
                                        typedDensity ?: params["density"]?.toIntOrNull()
                                            ?: GenerativePattern.DEFAULT_DENSITY
                                    ).coerceIn(0, GenerativePattern.MAX_DENSITY),
                                speed =
                                    (typedSpeed ?: legacySpeed ?: GenerativePattern.DEFAULT_SPEED)
                                        .coerceIn(GenerativePattern.MIN_SPEED, GenerativePattern.MAX_SPEED),
                                steps =
                                    (
                                        typedSteps ?: params["steps"]?.toIntOrNull()
                                            ?: GenerativePattern.DEFAULT_STEPS
                                    ).coerceIn(1, GenerativePattern.MAX_STEPS),
                            ),
                        palette = palette,
                        phase = phase,
                    )
                }

                "bg/metaballs" -> {
                    val typedSeed =
                        when (cue.params["seed"]?.kind) {
                            "int" -> cue.params["seed"]?.intValue?.toLong()
                            else -> null
                        }
                    val typedBalls =
                        when (cue.params["balls"]?.kind) {
                            "int" -> cue.params["balls"]?.intValue
                            else -> null
                        }
                    val typedRadius =
                        when (cue.params["radius"]?.kind) {
                            "float" -> cue.params["radius"]?.floatValue
                            else -> null
                        }
                    val typedSpeed =
                        when (cue.params["speed"]?.kind) {
                            "float" -> cue.params["speed"]?.floatValue
                            else -> null
                        }
                    val typedThreshold =
                        when (cue.params["threshold"]?.kind) {
                            "float" -> cue.params["threshold"]?.floatValue
                            else -> null
                        }
                    val legacyRadius = params["radius"]?.toFloatOrNull()?.takeIf { it.isFinite() }
                    val legacySpeed = params["speed"]?.toFloatOrNull()?.takeIf { it.isFinite() }
                    val legacyThreshold = params["threshold"]?.toFloatOrNull()?.takeIf { it.isFinite() }
                    MetaballsCard(
                        params =
                            MetaballsParams(
                                seed =
                                    (
                                        typedSeed ?: params["seed"]?.toLongOrNull()
                                            ?: Metaballs.DEFAULT_SEED
                                    ).coerceIn(0L, GenerativePattern.MAX_SEED),
                                balls =
                                    (
                                        typedBalls ?: params["balls"]?.toIntOrNull()
                                            ?: Metaballs.DEFAULT_BALLS
                                    ).coerceIn(0, Metaballs.MAX_BALLS),
                                radius =
                                    (typedRadius ?: legacyRadius ?: Metaballs.DEFAULT_RADIUS)
                                        .coerceIn(Metaballs.MIN_RADIUS, Metaballs.MAX_RADIUS),
                                speed =
                                    (typedSpeed ?: legacySpeed ?: Metaballs.DEFAULT_SPEED)
                                        .coerceIn(Metaballs.MIN_SPEED, Metaballs.MAX_SPEED),
                                threshold =
                                    (typedThreshold ?: legacyThreshold ?: Metaballs.DEFAULT_THRESHOLD)
                                        .coerceIn(Metaballs.MIN_THRESHOLD, Metaballs.MAX_THRESHOLD),
                            ),
                        palette = palette,
                        phase = phase,
                    )
                }

                "camera/pan-right" -> {
                    val token = CardText.numberTokens(text).firstOrNull()
                    val stripped = token?.let { CardText.stripToken(text, it) }
                    val labelText =
                        params["label"] ?: stripped?.ifBlank { "zoom lento" } ?: text.ifBlank { "zoom lento" }
                    PanRightCard(value = token ?: "92%", label = labelText, palette = palette, phase = phase)
                }

                "camera/tilt-rise" -> {
                    val token = CardText.numberTokens(text).firstOrNull()
                    val stripped = token?.let { CardText.stripToken(text, it) }
                    val labelText =
                        params["label"] ?: stripped?.ifBlank { "zoom lento" } ?: text.ifBlank { "zoom lento" }
                    TiltRiseCard(value = token ?: "92%", label = labelText, palette = palette, phase = phase)
                }

                "camera/focus-in" -> {
                    val token = CardText.numberTokens(text).firstOrNull()
                    FocusInCard(
                        value = token ?: "92%",
                        label = params["label"] ?: text.ifBlank { "zoom lento" },
                        palette = palette,
                        phase = phase,
                    )
                }

                "camera/orbit-drift" -> {
                    val token = CardText.numberTokens(text).firstOrNull()
                    OrbitDriftCard(
                        value = token ?: "92%",
                        label = params["label"] ?: text.ifBlank { "zoom lento" },
                        palette = palette,
                        phase = phase,
                    )
                }

                "data/donut-split" -> {
                    val percentMatches = Regex("""(\d{1,3})\s*%""").findAll(text)
                    val percents = percentMatches.mapNotNull { it.groupValues[1].toIntOrNull() }.toList()
                    val parts = CardText.pipeParts(text)
                    val shareA = params["a"]?.toIntOrNull() ?: percents.getOrElse(0) { 62 }
                    val shareB = params["b"]?.toIntOrNull() ?: percents.getOrElse(1) { 38 }
                    DonutSplitCard(
                        parts =
                            listOf(
                                DonutPart(
                                    label = params["aLabel"] ?: parts.getOrElse(0) { "Registrado" },
                                    share = shareA,
                                ),
                                DonutPart(
                                    label = params["bLabel"] ?: parts.getOrElse(1) { "Sin registro" },
                                    share = shareB,
                                ),
                            ),
                        palette = palette,
                        phase = phase,
                    )
                }

                "data/thermometer" -> {
                    val percent = params["percent"]?.toIntOrNull() ?: CardText.firstPercent(text) ?: 68
                    val percentToken = CardText.firstPercentToken(text)
                    val stripped = percentToken?.let { CardText.stripToken(text, it) }
                    val labelText =
                        params["label"] ?: stripped?.ifBlank { "del sueldo registrado" }
                            ?: text.ifBlank { "del sueldo registrado" }
                    ThermometerCard(percent = percent, label = labelText, palette = palette, phase = phase)
                }

                "data/ring-ticks" -> {
                    val percent = params["percent"]?.toIntOrNull() ?: CardText.firstPercent(text) ?: 68
                    val percentToken = CardText.firstPercentToken(text)
                    val stripped = percentToken?.let { CardText.stripToken(text, it) }
                    val labelText =
                        params["label"] ?: stripped?.ifBlank { "del sueldo registrado" }
                            ?: text.ifBlank { "del sueldo registrado" }
                    RingTicksCard(percent = percent, label = labelText, palette = palette, phase = phase)
                }

                "data/area-fill" -> {
                    val tokens = CardText.numberTokens(text)
                    val valueToken = tokens.firstOrNull()
                    val value =
                        params["value"] ?: valueToken?.let {
                            if (text.contains('$') && !it.startsWith("$")) "$" + it else it
                        } ?: "$18.400"
                    val numeric = tokens.drop(1).mapNotNull { numberValue(it) }
                    val maxPoint = (numeric.maxOrNull() ?: 1).coerceAtLeast(1)
                    val points =
                        if (numeric.size >= 2) {
                            numeric.map { (it * 100 / maxPoint).coerceIn(0, 100) }
                        } else {
                            listOf(22, 38, 34, 56, 48, 72, 64, 88)
                        }
                    AreaFillCard(
                        value = value,
                        label =
                            params["label"] ?: valueToken
                                ?.let { CardText.stripToken(text, it) }
                                ?.ifBlank { "fuga semanal" } ?: "fuga semanal",
                        points =
                            params["points"]
                                ?.split(",")
                                ?.mapNotNull { it.trim().toIntOrNull() }
                                ?.takeIf { it.size >= 2 } ?: points,
                        palette = palette,
                        phase = phase,
                    )
                }

                "data/waveform-bars" -> {
                    val numbers = CardText.numberTokens(text).mapNotNull { numberValue(it) }
                    val values =
                        params["values"]?.split(",")?.mapNotNull { it.trim().toIntOrNull() }?.takeIf { it.isNotEmpty() }
                            ?: numbers.ifEmpty { listOf(18, 42, 26, 60, 34, 78, 52, 88, 44, 66) }
                    WaveformBarsCard(values = values, palette = palette, phase = phase)
                }

                "emphasis/spotlight-ring" -> {
                    SpotlightRingCard(
                        text = text.ifBlank { "esto es lo que se escapa" },
                        palette = palette,
                        phase = phase,
                        overlay = overlay,
                    )
                }

                "emphasis/slash-reveal" -> {
                    val slashWord = CardText.longestWord(text)
                    val index = if (slashWord.isBlank()) -1 else text.indexOf(slashWord)
                    if (index >= 0) {
                        SlashRevealCard(
                            parts =
                                SlashParts(
                                    before = text.substring(0, index),
                                    slashWord = slashWord,
                                    after = text.substring(index + slashWord.length),
                                ),
                            palette = palette,
                            phase = phase,
                            overlay = overlay,
                        )
                    } else {
                        SlashRevealCard(
                            parts =
                                SlashParts(
                                    before = "El problema no es el ingreso: es la ",
                                    slashWord = "fuga",
                                    after = " diaria.",
                                ),
                            palette = palette,
                            phase = phase,
                            overlay = overlay,
                        )
                    }
                }

                "emphasis/bracket-focus" -> {
                    BracketFocusCard(
                        text = text.ifBlank { "esto es lo que se escapa" },
                        palette = palette,
                        phase = phase,
                        overlay = overlay,
                    )
                }

                "emphasis/arrow-drop" -> {
                    val target = CardText.longestWord(text).ifBlank { "fuga" }
                    val context = CardText.stripToken(text, target).ifBlank { "El dinero se va por la" }
                    ArrowDropCard(
                        context = context,
                        target = target,
                        palette = palette,
                        phase = phase,
                        overlay = overlay,
                    )
                }

                "emphasis/magnet-words" -> {
                    val words =
                        params["words"]?.split(",")?.map { it.trim() }?.filter { it.isNotEmpty() }
                            ?: text.split(Regex("""\s+""")).map { it.trim() }.filter { it.isNotEmpty() }
                    MagnetWordsCard(
                        words = words.ifEmpty { listOf("El", "dinero", "se", "evapora") },
                        palette = palette,
                        phase = phase,
                        overlay = overlay,
                    )
                }

                "host/live-badge" -> {
                    LiveBadgeCard(
                        label = params["label"] ?: text.ifBlank { "EN VIVO" },
                        palette = palette,
                        phase = phase,
                    )
                }

                "host/ticker-strip" -> {
                    TickerStripCard(
                        text = text.ifBlank { "El 92% se evapora sin registro" },
                        palette = palette,
                        phase = phase,
                    )
                }

                "host/avatar-intro" -> {
                    val parts = CardText.pipeParts(text)
                    val derivedInitials =
                        parts
                            .getOrElse(0) { "AF" }
                            .split(" ")
                            .mapNotNull { it.firstOrNull() }
                            .joinToString("")
                            .take(2)
                            .ifBlank { "AF" }
                    val initials = params["initials"] ?: derivedInitials
                    AvatarIntroCard(
                        name = params["name"] ?: parts.getOrElse(0) { "Alex Frontera" },
                        role = params["role"] ?: parts.getOrElse(1) { "Creador" },
                        initials = initials,
                        palette = palette,
                        phase = phase,
                    )
                }

                "host/qr-frame" -> {
                    QrFrameCard(
                        label = params["label"] ?: text.ifBlank { "Escaneá para seguir" },
                        seed = params["seed"]?.toIntOrNull() ?: 7,
                        palette = palette,
                        phase = phase,
                    )
                }

                "host/chapter-tag" -> {
                    ChapterTagCard(
                        label = params["label"] ?: text.ifBlank { "Capítulo 3" },
                        palette = palette,
                        phase = phase,
                    )
                }

                "narrative/timeline-date" -> {
                    val parts = CardText.pipeParts(text)
                    TimelineDateCard(
                        date = params["date"] ?: parts.getOrElse(0) { "2026" },
                        title = params["title"] ?: parts.getOrElse(1) { "El registro empezó" },
                        body = params["body"] ?: parts.getOrElse(2) { "Tres meses de gastos anotados a mano." },
                        palette = palette,
                        phase = phase,
                    )
                }

                "narrative/card-stack" -> {
                    val lines =
                        params["lines"]?.split(",")?.map { it.trim() }?.filter { it.isNotEmpty() }
                            ?: CardText.pipeParts(text).takeIf { it.isNotEmpty() }
                            ?: listOf("Registro", "Análisis", "Acción")
                    CardStackCard(lines = lines, palette = palette, phase = phase)
                }

                "narrative/number-sequence" -> {
                    val labels =
                        params["labels"]?.split(",")?.map { it.trim() }?.filter { it.isNotEmpty() }
                            ?: CardText.pipeParts(text).takeIf { it.isNotEmpty() }
                            ?: listOf("Registro", "Análisis", "Acción")
                    NumberSequenceCard(labels = labels, palette = palette, phase = phase)
                }

                "narrative/big-question" -> {
                    BigQuestionCard(
                        question = text.ifBlank { "¿Por qué se va el dinero?" },
                        palette = palette,
                        phase = phase,
                    )
                }

                "narrative/checklist" -> {
                    val items =
                        params["items"]?.split(",")?.map { it.trim() }?.filter { it.isNotEmpty() }
                            ?: CardText.pipeParts(text).takeIf { it.isNotEmpty() }
                            ?: listOf("Registrar el gasto", "Revisar la fuga", "Apartar el ahorro")
                    ChecklistCard(items = items, palette = palette, phase = phase)
                }

                "text/karaoke-fill" -> {
                    val words =
                        params["words"]?.split(",")?.map { it.trim() }?.filter { it.isNotEmpty() }
                            ?: text.split(Regex("""\s+""")).map { it.trim() }.filter { it.isNotEmpty() }
                    KaraokeFillCard(
                        words = words.ifEmpty { listOf("El", "92%", "se", "evapora") },
                        palette = palette,
                        phase = phase,
                    )
                }

                "text/outline-to-fill" -> {
                    OutlineToFillCard(
                        word = text.ifBlank { "evapora" },
                        palette = palette,
                        phase = phase,
                    )
                }

                "text/slide-words" -> {
                    SlideWordsCard(
                        text = text.ifBlank { "se evapora sin registro" },
                        palette = palette,
                        phase = phase,
                    )
                }

                "text/word-scramble" -> {
                    WordScrambleCard(
                        word = text.ifBlank { "evapora" },
                        palette = palette,
                        phase = phase,
                    )
                }

                "text/center-out" -> {
                    CenterOutCard(word = text.ifBlank { "evapora" }, palette = palette, phase = phase)
                }

                "transition/blinds" -> {
                    BlindsCard(palette = palette, phase = phase)
                }

                "transition/circle-wipe" -> {
                    CircleWipeCard(palette = palette, phase = phase)
                }

                "transition/split-flip" -> {
                    SplitFlipCard(palette = palette, phase = phase)
                }

                "transition/fade-veil" -> {
                    FadeVeilCard(palette = palette, phase = phase)
                }

                "transition/flip-reveal" -> {
                    val typedFront =
                        when (cue.params["front"]?.kind) {
                            "text" -> cue.params["front"]?.textValue?.takeIf { it.isNotEmpty() }
                            else -> null
                        }
                    val typedBack =
                        when (cue.params["back"]?.kind) {
                            "text" -> cue.params["back"]?.textValue?.takeIf { it.isNotEmpty() }
                            else -> null
                        }
                    val parts = CardText.pipeParts(text)
                    val valueToken = CardText.firstPercentToken(text) ?: CardText.numberTokens(text).firstOrNull()
                    FlipRevealCard(
                        frontLabel =
                            typedFront
                                ?: params["front"] ?: parts.getOrElse(0) { "¿La respuesta?" },
                        backValue =
                            typedBack
                                ?: params["back"]?.takeIf { it.isNotEmpty() }
                                ?: params["value"] ?: valueToken ?: "92%",
                        backLabel = params["label"] ?: parts.getOrElse(1) { "del sueldo registrado" },
                        palette = palette,
                        phase = phase,
                        timing = timing,
                    )
                }

                "text/depth-extrude" -> {
                    val firstWord = text.trim().split(Regex("""\s+""")).firstOrNull()
                    DepthExtrudeCard(
                        word = params["word"] ?: firstWord?.ifBlank { "evapora" } ?: "evapora",
                        palette = palette,
                        phase = phase,
                    )
                }

                "narrative/depth-stack" -> {
                    val lines =
                        params["lines"]?.split(",")?.map { it.trim() }?.filter { it.isNotEmpty() }
                            ?: CardText.pipeParts(text).takeIf { it.isNotEmpty() }
                            ?: listOf("Registro", "Análisis", "Acción")
                    DepthStackCard(lines = lines, palette = palette, phase = phase)
                }

                "narrative/route-draw" -> {
                    RouteDrawCard(
                        label = params["label"] ?: text.ifBlank { "El recorrido del gasto" },
                        palette = palette,
                        phase = phase,
                    )
                }

                "emphasis/back-pop" -> {
                    BackPopCard(
                        word = params["word"] ?: text.ifBlank { "evapora" },
                        sublabel = params["sublabel"] ?: "sin registro",
                        palette = palette,
                        phase = phase,
                        overlay = overlay,
                    )
                }

                else -> {
                    throw IllegalStateException(
                        "Unknown card '${cue.onScreen}' for beat ${cue.beatId}",
                    )
                }
            }
        }
    }

    private fun numberValue(token: String): Int? =
        token
            .removeSuffix("%")
            .replace(".", "")
            .replace(",", "")
            .toIntOrNull()
}
