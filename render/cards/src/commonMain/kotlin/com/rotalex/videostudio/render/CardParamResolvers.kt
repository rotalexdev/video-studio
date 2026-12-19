package com.rotalex.videostudio.render

/**
 * Typed-first parameter resolution for migrated cards (§4.3),
 * extracted from [CardRegistry] dispatch. Kept in its own small
 * file: the pinned interpreter resolves these plain functions
 * reliably here, while the same calls at the tail of the large
 * dispatch file silently degrade to stand-ins in golden renders
 * (probe-proven; see `docs/fastcompose-api-probe.md`).
 */
internal object CardParamResolvers {

    /**
     * Typed-first precedence helpers (§4.3): present typed value or
     * null. Plain functions dispatching on the mirror kind string —
     * sealed-subtype checks and member extensions resolve to
     * stand-ins in the pinned interpreter (probe-proven; see
     * `CardParams.kt`). Empty text/pairs mean absent (interpreter
     * stand-in guard, no JVM semantic change for real values).
     */
    private fun typedText(cue: SceneCue, name: String): String? =
        when (cue.params[name]?.kind) {
            "text" -> cue.params[name]?.textValue?.takeIf { it.isNotEmpty() }
            else -> null
        }

    private fun typedInt(cue: SceneCue, name: String): Int? =
        when (cue.params[name]?.kind) {
            "int" -> cue.params[name]?.intValue
            else -> null
        }

    private fun typedIntList(cue: SceneCue, name: String): List<Int>? =
        when (cue.params[name]?.kind) {
            "ints" -> cue.params[name]?.intList
            else -> null
        }

    private fun typedPairs(cue: SceneCue, name: String): List<Pair<String, Int>>? {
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
        val parsed = CardText.numberTokens(text)
            .mapNotNull { numberValue(it) }
            .map { it.coerceIn(12, 180) }
            .take(5)
        val fromParams = params["values"]?.split(",")?.mapNotNull { it.trim().toIntOrNull() }
        val values = typedIntList(cue, "values")?.takeIf { it.size >= 2 }
            ?: fromParams?.takeIf { it.size >= 2 }
            ?: if (parsed.size >= 2) parsed else listOf(48, 92, 64, 128, 84)
        return values to (typedText(cue, "label") ?: "")
    }

    internal fun resolveProgressRing(
        cue: SceneCue,
        text: String,
        params: Map<String, String>,
    ): Pair<Int, String> {
        val percent = typedInt(cue, "percent")
            ?: params["percent"]?.toIntOrNull() ?: CardText.firstPercent(text) ?: 68
        val percentToken = CardText.firstPercentToken(text)
        val label = typedText(cue, "label")
            ?: percentToken?.let { CardText.stripToken(text, it) }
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
        val question = typedText(cue, "title")
            ?: parts.getOrElse(0) { text }.ifBlank { "¿A dónde se va tu plata?" }
        val parsed = parts.drop(1).mapNotNull { segment ->
            val pair = CardText.splitPair(segment)
            val percent = CardText.firstPercent(pair.second)
                ?: pair.second.removeSuffix("%").trim().toIntOrNull()
            if (pair.first.isBlank() || percent == null) null else pair.first to percent
        }
        val fromParams = params["options"]?.split(",")?.mapNotNull { segment ->
            val pair = CardText.splitPair(segment)
            val pct = CardText.firstPercent(pair.second)
                ?: pair.second.removeSuffix("%").trim().toIntOrNull()
            if (pair.first.isBlank() || pct == null) null else pair.first to pct
        }?.takeIf { it.isNotEmpty() }
        val options = typedPairs(cue, "options")?.takeIf { it.isNotEmpty() }
            ?: fromParams ?: parsed.ifEmpty {
                listOf("Delivery" to 38, "Comida" to 27, "Varios" to 35)
            }
        return question to options
    }

    internal fun resolveKeywordPop(
        cue: SceneCue,
        text: String,
        params: Map<String, String>,
    ): Triple<String, String, String> {
        val keyword = typedText(cue, "keyword")
            ?: CardText.longestWord(text).ifBlank { "evapora" }
        val context = typedText(cue, "context")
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
        val frontLabel = typedText(cue, "front")
            ?: params["front"] ?: parts.getOrElse(0) { "¿La respuesta?" }
        val backValue = typedText(cue, "back") ?: params["value"] ?: valueToken ?: "92%"
        val backLabel = params["label"] ?: parts.getOrElse(1) { "del sueldo registrado" }
        return Triple(frontLabel, backValue, backLabel)
    }

    private fun numberValue(token: String): Int? =
        token
            .removeSuffix("%")
            .replace(".", "")
            .replace(",", "")
            .toIntOrNull()
}
