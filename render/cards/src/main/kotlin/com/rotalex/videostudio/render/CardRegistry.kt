package com.rotalex.videostudio.render

import androidx.compose.runtime.Composable

/**
 * Maps each of the 35 legacy card ids (§13.9) to its `@Composable`.
 *
 * Dispatch reads parameters from the cue's `onText`: structured text
 * uses `|` segments (and `:` inside a segment); plain text falls back
 * to percent/number tokens and the validated spike preview data.
 * Unknown ids throw — a failing card is never silenced (§13.5).
 * Stacked cards are validated by the engine registry but rendered by
 * later units; this dispatch draws the cue's main card.
 */
object CardRegistry {

    val ids: Set<String> = setOf(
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
    )

    @Composable
    fun Card(
        cue: SceneCue,
        palette: CardPalette = CardPalette.Default,
        account: String = "",
    ) {
        val text = cue.onText
        when (cue.onScreen) {
            "bg/quiet-stage" -> QuietStageCard(palette = palette)
            "camera/slow-push" -> {
                val token = CardText.numberTokens(text).firstOrNull()
                SlowPushCard(
                    value = token ?: "92%",
                    label = token?.let { CardText.stripToken(text, it) }
                        ?.ifBlank { "zoom lento" }
                        ?: text.ifBlank { "zoom lento" },
                    palette = palette,
                )
            }
            "data/bar-rise" -> {
                val parsed = CardText.numberTokens(text)
                    .mapNotNull { numberValue(it) }
                    .map { it.coerceIn(12, 180) }
                    .take(5)
                BarRiseCard(
                    values = if (parsed.size >= 2) parsed else listOf(48, 92, 64, 128, 84),
                    palette = palette,
                )
            }
            "data/counter-roll" -> {
                val token = CardText.numberTokens(text).firstOrNull() ?: "1.024"
                CounterRollCard(
                    value = token,
                    label = CardText.stripToken(text, token).ifBlank { "se fueron sin registro" },
                    delta = Regex("""\+\d+%[^|]*""").find(text)?.value?.trim() ?: "+38% este mes",
                    palette = palette,
                )
            }
            "data/progress-ring" -> {
                val percent = CardText.firstPercent(text) ?: 68
                val percentToken = CardText.firstPercentToken(text)
                ProgressRingCard(
                    percent = percent,
                    label = percentToken?.let { CardText.stripToken(text, it) }
                        ?.ifBlank { "del sueldo registrado" }
                        ?: text.ifBlank { "del sueldo registrado" },
                    palette = palette,
                )
            }
            "data/slider-stat" -> {
                val percent = CardText.firstPercent(text) ?: 32
                val percentToken = CardText.firstPercentToken(text)
                SliderStatCard(
                    label = percentToken?.let { CardText.stripToken(text, it) }
                        ?.ifBlank { "Ahorro real" }
                        ?: text.ifBlank { "Ahorro real" },
                    value = "$percent%",
                    filledFraction = percent / 100f,
                    palette = palette,
                )
            }
            "data/sparkline-metric" -> {
                val tokens = CardText.numberTokens(text)
                val valueToken = tokens.firstOrNull()
                val value = valueToken?.let {
                    if (text.contains('$') && !it.startsWith("$")) "$" + it else it
                } ?: "$18.400"
                val numeric = tokens.drop(1).mapNotNull { numberValue(it) }
                val points = if (numeric.size >= 2) {
                    val max = (numeric.maxOrNull() ?: 1).coerceAtLeast(1)
                    numeric.map { (it * 100 / max).coerceIn(0, 100) }
                } else {
                    listOf(22, 38, 34, 56, 48, 72, 64, 88)
                }
                SparklineMetricCard(
                    value = value,
                    label = valueToken?.let { CardText.stripToken(text, it) }
                        ?.ifBlank { "fuga semanal" }
                        ?: text.ifBlank { "fuga semanal" },
                    points = points,
                    palette = palette,
                )
            }
            "data/stat-card" -> {
                val parts = CardText.pipeParts(text)
                if (parts.size >= 2) {
                    StatCard(value = parts[0], label = parts[1], palette = palette)
                } else {
                    val token = CardText.firstPercentToken(text)
                        ?: CardText.numberTokens(text).firstOrNull()
                        ?: "92%"
                    StatCard(
                        value = token,
                        label = CardText.stripToken(text, token)
                            .ifBlank { text.ifBlank { "se evapora en 48 horas" } },
                        palette = palette,
                    )
                }
            }
            "data/step-line" -> {
                val piped = CardText.pipeParts(text)
                val fromCommas = text.split(',').map { it.trim() }.filter { it.isNotEmpty() }
                val steps = when {
                    piped.size > 1 -> piped
                    fromCommas.size > 1 -> fromCommas
                    else -> listOf("Alta", "Plan", "Fondo", "Meta")
                }.take(4)
                StepLineCard(
                    steps = steps,
                    currentIndex = (steps.size / 2).coerceIn(0, steps.lastIndex),
                    palette = palette,
                )
            }
            "data/unit-grid" -> {
                val fraction = Regex("""(\d+)\s*/\s*(\d+)""").find(text)
                val numbers = CardText.numberTokens(text)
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
                )
            }
            "emphasis/hand-circle" -> {
                val circled = CardText.longestWord(text).ifBlank { "falta" }
                HandCircleCard(
                    context = CardText.stripToken(text, circled).ifBlank { "El dinero no" },
                    circled = circled,
                    palette = palette,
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
                    )
                } else {
                    HighlightSweepCard(
                        before = "El problema no es el ingreso: es la ",
                        highlight = "fuga",
                        after = " diaria.",
                        palette = palette,
                    )
                }
            }
            "emphasis/spotlight-dim" -> SpotlightDimCard(
                text = text.ifBlank { "esto es lo que se escapa" },
                palette = palette,
            )
            "emphasis/strike-swap" -> {
                val parts = text.split(Regex("""\s*(→|->|\|)\s*"""))
                    .map { it.trim() }
                    .filter { it.isNotEmpty() }
                StrikeSwapCard(
                    oldText = parts.getOrElse(0) { "falta ingreso" },
                    newText = parts.getOrElse(1) { "falta registro" },
                    palette = palette,
                )
            }
            "host/corner-bubble" -> CornerBubbleCard(
                content = CardText.numberTokens(text).firstOrNull() ?: "92%",
                bubble = text.ifBlank { "se evapora en 48 horas" },
                palette = palette,
            )
            "host/follow-cta" -> {
                val parts = CardText.pipeParts(text)
                FollowCtaCard(
                    text = parts.getOrElse(0) { text }.ifBlank { "Elegí un número y registralo hoy" },
                    button = parts.getOrElse(1) { "Seguí la cuenta" },
                    palette = palette,
                )
            }
            "host/lower-third" -> {
                val parts = CardText.pipeParts(text)
                LowerThirdCard(
                    content = CardText.numberTokens(text).firstOrNull() ?: "92%",
                    name = parts.getOrElse(0) { account.ifBlank { "Mentalidad Feroz" } },
                    role = parts.getOrElse(1) { "Creador" },
                    palette = palette,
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
                SidePanelCard(content = content, title = title, body = body, palette = palette)
            }
            "narrative/chat-play" -> {
                val parts = CardText.sentenceParts(text)
                ChatPlayCard(
                    userText = parts.getOrElse(0) { "¿Por qué nunca llego a fin de mes?" },
                    replyText = parts.getOrElse(1) { "Porque no registrás la fuga diaria." },
                    palette = palette,
                )
            }
            "narrative/definition-card" -> {
                val segment = CardText.pipeParts(text).firstOrNull() ?: text
                val pair = CardText.splitPair(segment)
                DefinitionCard(
                    term = pair.first.ifBlank { "fuga diaria" },
                    definition = pair.second.ifBlank {
                        "El dinero que sale en gastos chicos, todos los días, sin dejar registro."
                    },
                    palette = palette,
                )
            }
            "narrative/duel-split" -> {
                val parts = CardText.pipeParts(text)
                val left = CardText.splitPair(parts.getOrElse(0) { "Sin registro: gastar" })
                val right = CardText.splitPair(parts.getOrElse(1) { "Con registro: elegir" })
                DuelSplitCard(
                    leftTitle = left.first.ifBlank { "Sin registro" },
                    leftValue = left.second.ifBlank { "gastar" },
                    rightTitle = right.first.ifBlank { "Con registro" },
                    rightValue = right.second.ifBlank { "elegir" },
                    palette = palette,
                )
            }
            "narrative/list-pop" -> {
                val parts = CardText.pipeParts(text)
                val title = if (parts.size > 1) parts[0] else "Cerrá la fuga"
                val itemsRaw = if (parts.size > 1) parts.drop(1).joinToString(";") else text
                val items = itemsRaw.split(';', '\n')
                    .map { it.trim() }
                    .filter { it.isNotEmpty() }
                    .ifEmpty { listOf("Anotá cada gasto", "Clasificá por semana", "Revisá la fuga") }
                    .take(4)
                ListPopCard(title = title, items = items, palette = palette)
            }
            "narrative/myth-switch" -> {
                val parts = CardText.pipeParts(text)
                MythSwitchCard(
                    myth = parts.getOrElse(0) { text }.ifBlank { "Si ganás más, se resuelve solo" },
                    truth = parts.getOrElse(1) { "Si registrás, lo ves y lo cortás" },
                    palette = palette,
                )
            }
            "narrative/poll-chips" -> {
                val parts = CardText.pipeParts(text)
                val question = parts.getOrElse(0) { text }.ifBlank { "¿A dónde se va tu plata?" }
                val parsed = parts.drop(1).mapNotNull { segment ->
                    val pair = CardText.splitPair(segment)
                    val percent = CardText.firstPercent(pair.second)
                        ?: pair.second.removeSuffix("%").trim().toIntOrNull()
                    if (pair.first.isBlank() || percent == null) null else pair.first to percent
                }
                PollChipsCard(
                    question = question,
                    options = parsed.ifEmpty {
                        listOf("Delivery" to 38, "Comida" to 27, "Varios" to 35)
                    },
                    palette = palette,
                )
            }
            "narrative/quiz-chips" -> {
                val parts = CardText.pipeParts(text)
                val question = parts.getOrElse(0) { text }.ifBlank { "¿Qué es la fuga diaria?" }
                val parsed = parts.drop(1)
                    .flatMap { it.split(';') }
                    .map { it.trim() }
                    .filter { it.isNotEmpty() }
                    .take(4)
                QuizChipsCard(
                    question = question,
                    options = parsed.ifEmpty {
                        listOf("Gasto hormiga", "Sueldo bajo", "La tarjeta", "La suerte")
                    },
                    correctIndex = 0,
                    palette = palette,
                )
            }
            "text/banner-tip" -> BannerTipCard(
                tip = text.ifBlank { "Pagá la tarjeta antes del vencimiento" },
                palette = palette,
            )
            "text/impact-open" -> ImpactOpenCard(
                text = text.ifBlank { "El 92 se evapora en 48 horas" },
                palette = palette,
            )
            "text/keyword-pop" -> {
                val keyword = CardText.longestWord(text).ifBlank { "evapora" }
                KeywordPopCard(
                    keyword = keyword,
                    context = CardText.stripToken(text, keyword).ifBlank { "El 92% se" },
                    palette = palette,
                )
            }
            "text/quote-card" -> {
                val parts = CardText.pipeParts(text)
                QuoteCardCard(
                    quote = parts.getOrElse(0) { text }
                        .ifBlank { "No es falta de ingreso. Es fuga sin registro." },
                    author = parts.getOrElse(1) { account.ifBlank { "Mentalidad Feroz" } },
                    palette = palette,
                )
            }
            "text/typewriter" -> TypewriterCard(
                text = text.ifBlank { "92% del sueldo sale sin dejar rastro" },
                palette = palette,
            )
            "text/word-rise" -> {
                val piped = CardText.pipeParts(text)
                val fromCommas = text.split(',').map { it.trim() }.filter { it.isNotEmpty() }
                val words = when {
                    piped.size > 1 -> piped
                    fromCommas.size > 1 -> fromCommas
                    text.isNotBlank() -> listOf(text)
                    else -> listOf("El dinero", "no falta", "se escapa")
                }.take(4)
                WordRiseCard(words = words, palette = palette)
            }
            "transition/black-slam" -> BlackSlamCard(palette = palette)
            "transition/color-slam" -> ColorSlamCard(palette = palette)
            "transition/shape-wipe" -> ShapeWipeCard(palette = palette)
            "transition/theme-flip" -> ThemeFlipCard(palette = palette)
            null -> QuietStageCard(palette = palette)
            else -> throw IllegalStateException(
                "Unknown card '${cue.onScreen}' for beat ${cue.beatId}",
            )
        }
    }

    private fun numberValue(token: String): Int? = token
        .removeSuffix("%")
        .replace(".", "")
        .replace(",", "")
        .toIntOrNull()
}
