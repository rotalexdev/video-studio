package com.rotalex.videostudio.render

/**
 * Typed-first parameter resolution for migrated cards (§4.3),
 * extracted from [CardRegistry] dispatch. Kept in its own small
 * file: the pinned interpreter resolves these plain functions
 * reliably here, while the same calls at the tail of the large
 * dispatch file silently degrade to stand-ins in golden renders
 * (probe-proven; see `docs/fastcompose-api-probe.md`).
 */
@Suppress("TooManyFunctions")
internal object CardParamResolvers {
    /**
     * Typed-first precedence helpers (§4.3): present typed value or
     * null. Plain functions dispatching on the mirror kind string —
     * sealed-subtype checks and member extensions resolve to
     * stand-ins in the pinned interpreter (probe-proven; see
     * `CardParamValue.kt`). Empty text/pairs mean absent (interpreter
     * stand-in guard, no JVM semantic change for real values).
     */
    private fun typedText(
        cue: SceneCue,
        name: String,
    ): String? =
        when (cue.params[name]?.kind) {
            "text" -> cue.params[name]?.textValue?.takeIf { it.isNotEmpty() }
            else -> null
        }

    private fun typedInt(
        cue: SceneCue,
        name: String,
    ): Int? =
        when (cue.params[name]?.kind) {
            "int" -> cue.params[name]?.intValue
            else -> null
        }

    private fun typedIntList(
        cue: SceneCue,
        name: String,
    ): List<Int>? =
        when (cue.params[name]?.kind) {
            "ints" -> cue.params[name]?.intList
            else -> null
        }

    private fun typedPairs(
        cue: SceneCue,
        name: String,
    ): List<Pair<String, Int>>? {
        val value = cue.params[name]
        if (value?.kind != "pairs") {
            return null
        }
        val pairs = mutableListOf<Pair<String, Int>>()
        val count = minOf(value.pairLabels.size, value.pairValues.size)
        for (index in 0 until count) {
            pairs += value.pairLabels[index] to value.pairValues[index]
        }
        return pairs.takeIf { it.isNotEmpty() }
    }

    /**
     * Pure per-card parameter resolution (§4.3 precedence: typed →
     * legacy `|params:` → `onText` heuristics → hardcoded default).
     * Extracted from dispatch so precedence is unit-testable; the
     * legacy expressions are preserved verbatim.
     */
    internal fun resolveBarRise(
        cue: SceneCue,
        text: String,
        params: Map<String, String>,
    ): Pair<List<Int>, String> {
        val parsed =
            CardText
                .numberTokens(text)
                .mapNotNull { numberValue(it) }
                .map { it.coerceIn(BAR_VALUE_MIN, BAR_VALUE_MAX) }
                .take(BAR_VALUE_COUNT)
        val fromParams = params["values"]?.split(",")?.mapNotNull { it.trim().toIntOrNull() }
        val values =
            typedIntList(cue, "values")?.takeIf { it.size >= 2 }
                ?: fromParams?.takeIf { it.size >= 2 }
                ?: if (parsed.size >= 2) {
                    parsed
                } else {
                    listOf(BAR_DEFAULT_1, BAR_DEFAULT_2, BAR_DEFAULT_3, BAR_DEFAULT_4, BAR_DEFAULT_5)
                }
        return values to (typedText(cue, "label") ?: params["label"]?.takeIf { it.isNotEmpty() } ?: "")
    }

    internal fun resolveProgressRing(
        cue: SceneCue,
        text: String,
        params: Map<String, String>,
    ): Pair<Int, String> {
        val percent =
            typedInt(cue, "percent")
                ?: params["percent"]?.toIntOrNull() ?: CardText.firstPercent(text) ?: DEFAULT_PERCENT
        val percentToken = CardText.firstPercentToken(text)
        val label =
            typedText(cue, "label")
                ?: params["label"]?.takeIf { it.isNotEmpty() }
                ?: percentToken
                    ?.let { CardText.stripToken(text, it) }
                    ?.ifBlank { "del sueldo registrado" }
                ?: text.ifBlank { "del sueldo registrado" }
        return percent to label
    }

    internal fun resolvePollChips(
        cue: SceneCue,
        text: String,
        params: Map<String, String>,
    ): Pair<String, List<Pair<String, Int>>> {
        val parts = CardText.pipeParts(text)
        val question =
            typedText(cue, "title")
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
            typedPairs(cue, "options")?.takeIf { it.isNotEmpty() }
                ?: fromParams ?: parsed.ifEmpty {
                listOf("Delivery" to POLL_DEFAULT_1, "Comida" to POLL_DEFAULT_2, "Varios" to POLL_DEFAULT_3)
            }
        return question to options
    }

    internal fun resolveKeywordPop(
        cue: SceneCue,
        text: String,
        params: Map<String, String>,
    ): Triple<String, String, String> {
        val keyword =
            typedText(cue, "keyword")
                ?: params["keyword"]?.takeIf { it.isNotEmpty() }
                ?: CardText.longestWord(text).ifBlank { "evapora" }
        val context =
            typedText(cue, "context")
                ?: params["context"]?.takeIf { it.isNotEmpty() }
                ?: CardText.stripToken(text, keyword).ifBlank { "El 92% se" }
        val footer = params["footer"] ?: "en 48 horas"
        return Triple(keyword, context, footer)
    }

    internal fun resolveFlipReveal(
        cue: SceneCue,
        text: String,
        params: Map<String, String>,
    ): Triple<String, String, String> {
        val parts = CardText.pipeParts(text)
        val valueToken = CardText.firstPercentToken(text) ?: CardText.numberTokens(text).firstOrNull()
        val frontLabel =
            typedText(cue, "front")
                ?: params["front"] ?: parts.getOrElse(0) { "¿La respuesta?" }
        val backValue =
            typedText(cue, "back")
                ?: params["back"]?.takeIf { it.isNotEmpty() }
                ?: params["value"] ?: valueToken ?: "92%"
        val backLabel = params["label"] ?: parts.getOrElse(1) { "del sueldo registrado" }
        return Triple(frontLabel, backValue, backLabel)
    }

    private fun numberValue(token: String): Int? =
        token
            .removeSuffix("%")
            .replace(".", "")
            .replace(",", "")
            .toIntOrNull()

    private const val BAR_VALUE_MIN: Int = 12
    private const val BAR_VALUE_MAX: Int = 180
    private const val BAR_VALUE_COUNT: Int = 5
    private const val BAR_DEFAULT_1: Int = 48
    private const val BAR_DEFAULT_2: Int = 92
    private const val BAR_DEFAULT_3: Int = 64
    private const val BAR_DEFAULT_4: Int = 128
    private const val BAR_DEFAULT_5: Int = 84
    private const val DEFAULT_PERCENT: Int = 68
    private const val POLL_DEFAULT_1: Int = 38
    private const val POLL_DEFAULT_2: Int = 27
    private const val POLL_DEFAULT_3: Int = 35

    private fun typedFloat(
        cue: SceneCue,
        name: String,
    ): Float? =
        when (cue.params[name]?.kind) {
            "float" -> cue.params[name]?.floatValue
            else -> null
        }

    /**
     * Pure `bg/flow-field` parameter resolution (§4.3 precedence:
     * typed -> legacy `|params:` -> hardcoded default), clamped to
     * the declared ranges. Mirrored inline by the registry dispatch.
     */
    internal fun resolveFlowField(
        cue: SceneCue,
        params: Map<String, String>,
    ): FlowFieldParams {
        val seed =
            typedInt(cue, "seed")?.toLong()
                ?: params["seed"]?.toLongOrNull() ?: FlowField.DEFAULT_SEED
        val density =
            (typedInt(cue, "density") ?: params["density"]?.toIntOrNull() ?: FlowField.DEFAULT_DENSITY)
                .coerceIn(ZERO_INT, FlowField.MAX_PARTICLES)
        val scale =
            (typedFloat(cue, "scale") ?: params["scale"]?.toFloatOrNull() ?: FlowField.DEFAULT_SCALE)
                .coerceIn(FlowField.MIN_SCALE, FlowField.MAX_SCALE)
        val speed =
            (typedFloat(cue, "speed") ?: params["speed"]?.toFloatOrNull() ?: FlowField.DEFAULT_SPEED)
                .coerceIn(FlowField.MIN_SPEED, FlowField.MAX_SPEED)
        return FlowFieldParams(seed = seed, density = density, scale = scale, speed = speed)
    }

    /**
     * Pure `bg/liquid-waves` parameter resolution (§4.3 precedence:
     * typed -> legacy `|params:` -> hardcoded default), clamped to
     * the declared ranges. Mirrored inline by the registry dispatch.
     */
    internal fun resolveLiquidWaves(
        cue: SceneCue,
        params: Map<String, String>,
    ): LiquidParams {
        val seed =
            typedInt(cue, "seed")?.toLong()
                ?: params["seed"]?.toLongOrNull() ?: LiquidWaves.DEFAULT_SEED
        val level =
            (typedFloat(cue, "level") ?: params["level"]?.toFloatOrNull() ?: LiquidWaves.DEFAULT_LEVEL)
                .coerceIn(LiquidWaves.MIN_LEVEL, LiquidWaves.MAX_LEVEL)
        val layers =
            (typedInt(cue, "layers") ?: params["layers"]?.toIntOrNull() ?: LiquidWaves.DEFAULT_LAYERS)
                .coerceIn(1, LiquidWaves.MAX_LAYERS)
        val speed =
            (typedFloat(cue, "speed") ?: params["speed"]?.toFloatOrNull() ?: LiquidWaves.DEFAULT_SPEED)
                .coerceIn(LiquidWaves.MIN_SPEED, LiquidWaves.MAX_SPEED)
        val amplitude =
            (typedFloat(cue, "amplitude") ?: params["amplitude"]?.toFloatOrNull() ?: LiquidWaves.DEFAULT_AMPLITUDE)
                .coerceIn(LiquidWaves.MIN_AMPLITUDE, LiquidWaves.MAX_AMPLITUDE)
        return LiquidParams(seed = seed, level = level, layers = layers, speed = speed, amplitude = amplitude)
    }

    /**
     * Pure `bg/parallax-motes` parameter resolution (§4.3 precedence:
     * typed -> legacy `|params:` -> hardcoded default), clamped to
     * the declared ranges. Mirrored inline by the registry dispatch.
     */
    internal fun resolveParallaxMotes(
        cue: SceneCue,
        params: Map<String, String>,
    ): ParallaxParams {
        val seed =
            typedInt(cue, "seed")?.toLong()
                ?: params["seed"]?.toLongOrNull() ?: ParallaxMotes.DEFAULT_SEED
        val layers =
            (typedInt(cue, "layers") ?: params["layers"]?.toIntOrNull() ?: ParallaxMotes.DEFAULT_LAYERS)
                .coerceIn(1, ParallaxMotes.MAX_LAYERS)
        val motes =
            (typedInt(cue, "motes") ?: params["motes"]?.toIntOrNull() ?: ParallaxMotes.DEFAULT_MOTES)
                .coerceIn(ZERO_INT, ParallaxMotes.MAX_MOTES)
        val drift =
            (typedFloat(cue, "drift") ?: params["drift"]?.toFloatOrNull() ?: ParallaxMotes.DEFAULT_DRIFT)
                .coerceIn(ParallaxMotes.MIN_DRIFT, ParallaxMotes.MAX_DRIFT)
        val speed =
            (typedFloat(cue, "speed") ?: params["speed"]?.toFloatOrNull() ?: ParallaxMotes.DEFAULT_SPEED)
                .coerceIn(ParallaxMotes.MIN_SPEED, ParallaxMotes.MAX_SPEED)
        return ParallaxParams(seed = seed, layers = layers, motes = motes, drift = drift, speed = speed)
    }

    /**
     * Finite-only float: NaN/Infinity from a legacy string parse
     * fall back to [fallback] instead of poisoning the clamp.
     */
    private fun finiteOr(
        value: Float?,
        fallback: Float,
    ): Float = if (value != null && value.isFinite()) value else fallback

    /** Seed normalized to 0..[max] in every route (typed and legacy alike). */
    private fun normalizedSeed(
        value: Long?,
        fallback: Long,
        max: Long,
    ): Long = (value ?: fallback).coerceIn(0L, max)

    /**
     * Pure `bg/generative-pattern` parameter resolution (§4.3
     * precedence: typed -> legacy `|params:` -> hardcoded
     * default), clamped to the declared ranges, non-finite legacy
     * floats falling back to defaults, seed normalized in every
     * route. Mirrored inline by the registry dispatch.
     */
    internal fun resolveGenerative(
        cue: SceneCue,
        params: Map<String, String>,
    ): GenerativeParams {
        val seed =
            normalizedSeed(
                typedInt(cue, "seed")?.toLong() ?: params["seed"]?.toLongOrNull(),
                GenerativePattern.DEFAULT_SEED,
                GenerativePattern.MAX_SEED,
            )
        val mode =
            GenerativeMode.fromWire(typedText(cue, "mode") ?: params["mode"])
                ?: GenerativePattern.DEFAULT_MODE
        val density =
            (typedInt(cue, "density") ?: params["density"]?.toIntOrNull() ?: GenerativePattern.DEFAULT_DENSITY)
                .coerceIn(ZERO_INT, GenerativePattern.MAX_DENSITY)
        val speedRaw =
            typedFloat(cue, "speed")
                ?: params["speed"]?.toFloatOrNull()?.takeIf { it.isFinite() }
        val speed =
            finiteOr(speedRaw, GenerativePattern.DEFAULT_SPEED)
                .coerceIn(GenerativePattern.MIN_SPEED, GenerativePattern.MAX_SPEED)
        val steps =
            (typedInt(cue, "steps") ?: params["steps"]?.toIntOrNull() ?: GenerativePattern.DEFAULT_STEPS)
                .coerceIn(1, GenerativePattern.MAX_STEPS)
        return GenerativeParams(seed = seed, mode = mode, density = density, speed = speed, steps = steps)
    }

    /**
     * Pure `bg/metaballs` parameter resolution (§4.3 precedence:
     * typed -> legacy `|params:` -> hardcoded default), clamped to
     * the declared ranges, non-finite legacy floats falling back
     * to defaults, seed normalized in every route. Mirrored
     * inline by the registry dispatch.
     */
    internal fun resolveMetaballs(
        cue: SceneCue,
        params: Map<String, String>,
    ): MetaballsParams {
        val seed =
            normalizedSeed(
                typedInt(cue, "seed")?.toLong() ?: params["seed"]?.toLongOrNull(),
                Metaballs.DEFAULT_SEED,
                GenerativePattern.MAX_SEED,
            )
        val balls =
            (typedInt(cue, "balls") ?: params["balls"]?.toIntOrNull() ?: Metaballs.DEFAULT_BALLS)
                .coerceIn(ZERO_INT, Metaballs.MAX_BALLS)
        val radiusRaw =
            typedFloat(cue, "radius")
                ?: params["radius"]?.toFloatOrNull()?.takeIf { it.isFinite() }
        val radius =
            finiteOr(radiusRaw, Metaballs.DEFAULT_RADIUS)
                .coerceIn(Metaballs.MIN_RADIUS, Metaballs.MAX_RADIUS)
        val speedRaw =
            typedFloat(cue, "speed")
                ?: params["speed"]?.toFloatOrNull()?.takeIf { it.isFinite() }
        val speed =
            finiteOr(speedRaw, Metaballs.DEFAULT_SPEED)
                .coerceIn(Metaballs.MIN_SPEED, Metaballs.MAX_SPEED)
        val thresholdRaw =
            typedFloat(cue, "threshold")
                ?: params["threshold"]?.toFloatOrNull()?.takeIf { it.isFinite() }
        val threshold =
            finiteOr(thresholdRaw, Metaballs.DEFAULT_THRESHOLD)
                .coerceIn(Metaballs.MIN_THRESHOLD, Metaballs.MAX_THRESHOLD)
        return MetaballsParams(
            seed = seed,
            balls = balls,
            radius = radius,
            speed = speed,
            threshold = threshold,
        )
    }

    private const val ZERO_INT: Int = 0
}
