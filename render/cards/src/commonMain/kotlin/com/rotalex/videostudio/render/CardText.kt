package com.rotalex.videostudio.render

/**
 * Pure cue-text helpers the registry dispatch uses to feed each card's
 * parameters from a cue's `onText`. Structured cues use `|` segments
 * (and `:` inside a segment); plain text falls back to the first
 * percent/number token, the longest word, or the card defaults.
 */
internal object CardText {

    private val percentRegex = Regex("""(\d{1,3})\s*%""")
    private val numberRegex = Regex("""\d[\d.,]*%?""")
    private val whitespaceRegex = Regex("""\s+""")

    fun firstPercent(text: String): Int? = percentRegex.find(text)
        ?.groupValues
        ?.get(1)
        ?.toIntOrNull()
        ?.takeIf { it in 0..100 }

    fun firstPercentToken(text: String): String? = percentRegex.find(text)?.value

    fun numberTokens(text: String): List<String> = numberRegex.findAll(text)
        .map { it.value.trimEnd('.', ',') }
        .filter { it.isNotEmpty() }
        .toList()

    fun pipeParts(text: String): List<String> = text.split('|')
        .map { it.trim() }
        .filter { it.isNotEmpty() }

    fun longestWord(text: String): String = text.split(whitespaceRegex)
        .map { it.trim('.', ',', '!', '?', '¿', '¡', ':', ';', '"', '\'', '(', ')') }
        .filter { it.isNotEmpty() }
        .maxByOrNull { it.length }
        ?: ""

    fun stripToken(text: String, token: String): String {
        if (token.isBlank()) return collapse(text)
        val index = text.indexOf(token)
        if (index < 0) return collapse(text)
        return collapse(text.removeRange(index, index + token.length))
    }

    fun sentenceParts(text: String): List<String> {
        val piped = pipeParts(text)
        if (piped.size > 1) return piped
        val trimmed = text.trim()
        val dot = trimmed.indexOf('.')
        return if (dot >= 0 && dot < trimmed.lastIndex) {
            listOf(trimmed.substring(0, dot + 1), trimmed.substring(dot + 1).trim())
                .filter { it.isNotEmpty() }
        } else {
            listOf(trimmed).filter { it.isNotEmpty() }
        }
    }

    fun splitPair(segment: String): Pair<String, String> {
        val colon = segment.indexOf(':')
        return if (colon >= 0) {
            segment.substring(0, colon).trim() to segment.substring(colon + 1).trim()
        } else {
            segment.trim() to ""
        }
    }

    /**
     * Splits a trailing `|params:key=value;key=value` segment off the
     * cue text (fine per-card parameters, §13.9 polish). Returns the
     * clean display text and the parsed pairs; plain text is returned
     * untouched with an empty map.
     */
    fun parseParams(text: String): Pair<String, Map<String, String>> {
        val marker = "|params:"
        val index = text.lastIndexOf(marker)
        if (index < 0) return text to emptyMap()
        val clean = text.substring(0, index).trim()
        // Manual map build: List.toMap has no interpreter binding
        // (stand-in), which silently dropped every legacy param
        // in fast-compose renders (fix-batch §2 smoke-proven).
        val params = mutableMapOf<String, String>()
        for (part in text.substring(index + marker.length).split(';')) {
            val eq = part.indexOf('=')
            if (eq > 0) {
                params[part.substring(0, eq).trim()] = part.substring(eq + 1).trim()
            }
        }
        return clean to params
    }

    private fun collapse(raw: String): String =
        raw.replace(whitespaceRegex, " ").trim()
}
