package com.rotalex.videostudio.core.engine.script

import com.rotalex.videostudio.core.domain.Script
import com.rotalex.videostudio.core.domain.ScriptCheck
import com.rotalex.videostudio.core.domain.ScriptValidation
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Validates a [Script] against its style, mirroring the legacy `guionstyles`
 * `validate()` checks one by one: temporal coverage, hook window and punch,
 * duration range, required CTA, declared `on_screen`, voice density band,
 * sentence length, text hygiene, and declared b-roll where the style demands
 * it. Check ids and thresholds are the legacy ones; labels are English.
 */
class ScriptValidator {
    fun validate(script: Script): ScriptValidation {
        val duration = script.duration?.takeIf { it != 0.0 }
            ?: script.beats.lastOrNull()?.tOut
            ?: 0.0
        val style = GuionStyles.find(script.style)
            ?: return ScriptValidation(
                ok = false,
                style = script.style,
                duration = duration,
                checks = listOf(
                    ScriptCheck(
                        id = "estilo",
                        label = "Recognized style",
                        ok = false,
                        detail = "style \"${script.style}\" does not exist",
                    ),
                ),
            )

        val beats = script.beats
        val wpm = script.voiceWpm ?: DEFAULT_WPM
        val checks = mutableListOf<ScriptCheck>()

        var prev = 0.0
        var coverageOk = true
        var coverageDetail = ""
        for (beat in beats) {
            if (abs(beat.tIn - prev) > FRAME / 2) {
                coverageOk = false
                coverageDetail = "gap/overlap before \"${beat.id}\" " +
                    "(${format(prev, 2)}s -> ${format(beat.tIn, 2)}s)"
                break
            }
            if (!(beat.tOut > beat.tIn)) {
                coverageOk = false
                coverageDetail = "beat \"${beat.id}\" has no duration"
                break
            }
            prev = beat.tOut
        }
        if (coverageOk && abs(prev - duration) > FRAME / 2) {
            coverageOk = false
            coverageDetail = "beats end at ${format(prev, 2)}s but the duration is ${format(duration, 2)}s"
        }
        checks += ScriptCheck(
            id = "cobertura",
            label = "Beat windows cover [0, duration] with no gaps",
            ok = coverageOk,
            detail = coverageDetail.ifEmpty { "${beats.size} beats · ${format(duration, 2)}s" },
        )

        val hook = beats.firstOrNull()
        if (hook != null) {
            val hookDuration = hook.tOut - hook.tIn
            checks += ScriptCheck(
                id = "hook-ventana",
                label = "Hook lasts at most ${format(HOOK_MAX, 1)}s",
                ok = hookDuration <= HOOK_MAX + FRAME / 2,
                detail = "${format(hookDuration, 2)}s",
            )
            val firstSentence = sentences(hook.voice).firstOrNull() ?: ""
            val punchWords = countWords(firstSentence)
            checks += ScriptCheck(
                id = "hook-punch",
                label = "First hook sentence has at most $HOOK_SENTENCE_MAX words",
                ok = punchWords > 0 && punchWords <= HOOK_SENTENCE_MAX,
                detail = "$punchWords words — \"${shortPhrase(firstSentence, 8)}" +
                    "${if (punchWords > 8) "…" else ""}\"",
            )
        }

        val inRange = duration >= style.minDuration - FRAME && duration <= style.maxDuration + FRAME
        checks += ScriptCheck(
            id = "duracion",
            label = "Duration ${style.minDuration}-${style.maxDuration}s " +
                "(ideal ${style.idealDuration}s)",
            ok = inRange,
            detail = "${format(duration, 1)}s",
        )

        if (style.ctaRequired) {
            val last = beats.lastOrNull()
            val hasCta = last != null && CTA_PATTERN.containsMatchIn(last.voice.lowercase(Locale.ROOT))
            checks += ScriptCheck(
                id = "cta",
                label = "CTA present at the end (the style requires it)",
                ok = hasCta,
                detail = if (last != null) "\"${shortPhrase(last.voice, 6)}…\"" else "no beats",
            )
        }

        val withoutCard = beats.filter { it.onScreen.isNullOrEmpty() }.map { it.id }
        checks += ScriptCheck(
            id = "on-screen",
            label = "Every beat declares on_screen",
            ok = withoutCard.isEmpty(),
            detail = withoutCard.joinToString(" · ").ifEmpty { "OK" },
        )

        val dense = mutableListOf<String>()
        val dead = mutableListOf<String>()
        for (beat in beats) {
            val windowSeconds = maxOf(beat.tOut - beat.tIn, 0.001)
            val ppm = countWords(beat.voice).toDouble() / windowSeconds * 60.0
            if (ppm > wpm * WPS_MAX) dense += "${beat.id} (${ppm.roundToInt()} ppm)"
            if (ppm < wpm * WPS_MIN) dead += "${beat.id} (${ppm.roundToInt()} ppm)"
        }
        checks += ScriptCheck(
            id = "voz-densa",
            label = "Voice is not rushed (at most ${(wpm * WPS_MAX).roundToInt()} ppm)",
            ok = dense.isEmpty(),
            detail = dense.joinToString(" · ").ifEmpty { "OK" },
        )
        checks += ScriptCheck(
            id = "voz-muerta",
            label = "Voice has no dead air (at least ${(wpm * WPS_MIN).roundToInt()} ppm)",
            ok = dead.isEmpty(),
            detail = dead.joinToString(" · ").ifEmpty { "OK" },
        )

        val longSentences = mutableListOf<String>()
        for (beat in beats) {
            for (sentence in sentences(beat.voice)) {
                if (countWords(sentence) > SENTENCE_MAX) {
                    longSentences += "${beat.id}: \"${shortPhrase(sentence, 6)}…\""
                }
            }
        }
        checks += ScriptCheck(
            id = "oraciones",
            label = "Sentences have at most $SENTENCE_MAX words",
            ok = longSentences.isEmpty(),
            detail = longSentences.joinToString(" · ").ifEmpty { "OK" },
        )

        val dirty = mutableListOf<String>()
        for (beat in beats) {
            if (hasEmoji(beat.voice)) dirty += "${beat.id}: emoji in the voice-over"
            val letters = beat.voice.filter { it in LETTER_SET }
            if (letters.length > 10 && letters == letters.uppercase(Locale.ROOT)) {
                dirty += "${beat.id}: all caps"
            }
        }
        checks += ScriptCheck(
            id = "higiene",
            label = "No emojis and no all-caps voice-over",
            ok = dirty.isEmpty(),
            detail = dirty.joinToString(" · ").ifEmpty { "OK" },
        )

        val withoutBroll = mutableListOf<String>()
        beats.forEachIndexed { index, beat ->
            val wantsBroll = style.beatBroll.getOrNull(index) == true
            val declaresBroll = beat.broll == true || !beat.brollCue.isNullOrEmpty()
            if (wantsBroll && !declaresBroll) withoutBroll += beat.id
        }
        checks += ScriptCheck(
            id = "broll",
            label = "Beats that need b-roll declare it",
            ok = withoutBroll.isEmpty(),
            detail = withoutBroll.joinToString(" · ").ifEmpty { "OK" },
        )

        return ScriptValidation(
            ok = checks.all { it.ok },
            style = style.id,
            duration = duration,
            checks = checks,
        )
    }

    private fun countWords(text: String): Int {
        if (text.isBlank()) return 0
        return text.trim().split(WORD_SPLIT).filter { it.isNotEmpty() }.size
    }

    private fun shortPhrase(text: String, count: Int): String {
        if (text.isBlank()) return ""
        return text.trim().split(WORD_SPLIT).filter { it.isNotEmpty() }.take(count).joinToString(" ")
    }

    private fun sentences(text: String): List<String> {
        val out = mutableListOf<String>()
        val current = StringBuilder()
        for (index in text.indices) {
            val ch = text[index]
            current.append(ch)
            val opensBoundary = ch == '.' || ch == '!' || ch == '?' || ch == '…'
            val followedBySpace = index + 1 >= text.length || text[index + 1] == ' ' || text[index + 1] == '\n'
            if (opensBoundary && followedBySpace) {
                val rest = if (index + 2 <= text.length) text.substring(index + 2) else ""
                val nextStartsLowercase = rest.isNotEmpty() &&
                    ((rest[0] in 'a'..'z') || rest[0] in "áéíóúñü")
                if (nextStartsLowercase && countWords(current.toString()) <= 5) continue
                out += current.toString().trim()
                current.clear()
            }
        }
        if (current.toString().trim().isNotEmpty()) out += current.toString().trim()
        return out
    }

    private fun hasEmoji(text: String): Boolean {
        var index = 0
        while (index < text.length) {
            val codePoint = text.codePointAt(index)
            if (codePoint in 0x1F000..0x1FAFF || codePoint in 0x2600..0x27BF || codePoint == 0xFE0F) {
                return true
            }
            index += Character.charCount(codePoint)
        }
        return false
    }

    private fun format(value: Double, decimals: Int): String =
        String.format(Locale.ROOT, "%.${decimals}f", value)

    private companion object {
        const val FPS = 30.0
        val FRAME = 1.0 / FPS
        const val DEFAULT_WPM = 155
        const val WPS_MIN = 0.72
        const val WPS_MAX = 1.18
        const val HOOK_MAX = 3.0
        const val SENTENCE_MAX = 16
        const val HOOK_SENTENCE_MAX = 12
        val WORD_SPLIT = Regex("\\s+")
        val CTA_PATTERN = Regex("segu[ií]|suscrib[ií]|contest[aá]|coment[aá]|guard[aá]|aplic[aá]|uni[íte]|arranc[aá]")
        val LETTER_SET: Set<Char> =
            (('A'..'Z') + ('a'..'z') + "ÁÉÍÓÚÑáéíóúñÜü".toList()).toSet()
    }
}
