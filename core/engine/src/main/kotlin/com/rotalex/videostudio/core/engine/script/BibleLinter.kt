package com.rotalex.videostudio.core.engine.script

import com.rotalex.videostudio.core.domain.BibleCheck
import com.rotalex.videostudio.core.domain.Script
import com.rotalex.videostudio.core.domain.StyleBible
import java.text.Normalizer
import java.util.Locale

/**
 * Lints a [Script] against the [StyleBible] of its account, mirroring the
 * legacy `biblia_estilo.py` `check_guion()` one check at a time.
 *
 * All matching runs on legacy-normalized text (lowercase, no combining
 * marks, punctuation collapsed), so bible patterns are written without
 * accents. Check ids are the legacy ones; details are English.
 */
class BibleLinter {
    fun lint(script: Script, bible: StyleBible): List<BibleCheck> {
        val beats = script.beats
        if (beats.isEmpty()) {
            return listOf(BibleCheck(check = "beats", ok = false, detail = "no beats"))
        }

        val checks = mutableListOf<BibleCheck>()

        val first = beats.first()
        val hookNormalized = normalize("${first.voice} ${first.onText}")
        val greeting = SALUDOS.firstOrNull { greeting ->
            hookNormalized.startsWith(greeting) || " $greeting " in " $hookNormalized "
        }
        checks += BibleCheck(
            check = "hook_sin_saludo",
            ok = greeting == null,
            detail = if (greeting != null) {
                "the hook opens with \"$greeting\" (beat ${first.id})"
            } else {
                ""
            },
        )

        val samples = mutableListOf<TextSample>()
        if (script.topic.isNotEmpty()) {
            samples += TextSample(beatId = "-", field = "topic", normalized = normalize(script.topic))
        }
        for (beat in beats) {
            val beatId = beat.id.ifEmpty { "-" }
            if (beat.voice.isNotEmpty()) {
                samples += TextSample(beatId = beatId, field = "voice", normalized = normalize(beat.voice))
            }
            if (beat.onText.isNotEmpty()) {
                samples += TextSample(beatId = beatId, field = "on_text", normalized = normalize(beat.onText))
            }
        }

        val forbiddenHits = mutableListOf<String>()
        for (sample in samples) {
            for (pattern in bible.forbiddenPhrases.map { normalize(it) }) {
                if (boundaryMatches(pattern, sample.normalized)) {
                    forbiddenHits += "\"$pattern\" in ${sample.beatId}/${sample.field}"
                }
            }
        }
        checks += BibleCheck(
            check = "frases_prohibidas",
            ok = forbiddenHits.isEmpty(),
            detail = forbiddenHits.take(4).joinToString("; "),
        )

        val avoidedHits = mutableListOf<String>()
        for (sample in samples) {
            for (word in bible.avoidedVocab) {
                if (boundaryMatches(normalize(word), sample.normalized)) {
                    avoidedHits += "\"$word\" in ${sample.beatId}/${sample.field}"
                }
            }
        }
        checks += BibleCheck(
            check = "vocab_evitado",
            ok = avoidedHits.isEmpty(),
            detail = avoidedHits.take(4).joinToString("; "),
        )

        if (bible.treatment == "voseo") {
            val tuteoHits = mutableListOf<String>()
            for (sample in samples) {
                for (word in TUTEO) {
                    if (boundaryMatches(word, sample.normalized)) {
                        tuteoHits += "\"$word\" in ${sample.beatId}/${sample.field}"
                    }
                }
            }
            checks += BibleCheck(
                check = "tuteo",
                ok = tuteoHits.isEmpty(),
                detail = tuteoHits.take(4).joinToString("; "),
            )
        } else {
            checks += BibleCheck(check = "tuteo", ok = true, detail = "(n/a)")
        }

        val sentences = beats.flatMap { beat ->
            legacySentences(beat.voice).map { sentence -> beat.id to sentence }
        }
        val longSentences = sentences.filter { countWords(it.second) > bible.maxWords }
        checks += BibleCheck(
            check = "frase_larga",
            ok = longSentences.isEmpty(),
            detail = longSentences.take(3).joinToString("; ") { (beatId, sentence) ->
                "$beatId: ${countWords(sentence)} words"
            },
        )

        val average = if (sentences.isEmpty()) {
            0.0
        } else {
            sentences.sumOf { countWords(it.second) }.toDouble() / sentences.size
        }
        checks += BibleCheck(
            check = "promedio_alto",
            ok = average <= bible.averageMax,
            detail = "average ${format(average, 1)} (max ${bible.averageMax})",
        )

        val last = beats.last()
        val ctaNormalized = normalize("${last.voice} ${last.onText}")
        val ctaPatterns = bible.ctaPatterns.map { normalize(it) }
        val usedPatterns = ctaPatterns.filter { boundaryMatches(it, ctaNormalized) }
        val lastIsCta = "cta" in last.id.lowercase(Locale.ROOT) || "cta" in last.role.lowercase(Locale.ROOT)
        if (lastIsCta && ctaPatterns.isNotEmpty()) {
            checks += BibleCheck(
                check = "cta_debil",
                ok = usedPatterns.isNotEmpty(),
                detail = if (usedPatterns.isNotEmpty()) {
                    ""
                } else {
                    "the CTA uses no pattern of the account (${ctaPatterns.take(5).joinToString(", ")}...)"
                },
            )
        } else {
            checks += BibleCheck(
                check = "cta_debil",
                ok = true,
                detail = "(last beat has no CTA role)",
            )
        }

        if (bible.numbersRequireData) {
            val withoutNumber = beats
                .filter { DATO_ROLE.containsMatchIn(it.role.lowercase(Locale.ROOT)) }
                .filter { !hasNumber(normalize("${it.voice} ${it.onText}")) }
                .map { it.id }
            checks += BibleCheck(
                check = "dato_sin_numero",
                ok = withoutNumber.isEmpty(),
                detail = withoutNumber.joinToString(", "),
            )
        } else {
            checks += BibleCheck(check = "dato_sin_numero", ok = true, detail = "(n/a)")
        }

        if (bible.requireNumberSource) {
            val withoutSource = beats
                .filter { beat ->
                    val normalized = normalize("${beat.voice} ${beat.onText}")
                    isClaim(normalized) && ORIGEN.none { origin -> origin in normalized }
                }
                .map { it.id }
            checks += BibleCheck(
                check = "numero_sin_origen",
                ok = withoutSource.isEmpty(),
                detail = withoutSource.joinToString(", "),
            )
        } else {
            checks += BibleCheck(check = "numero_sin_origen", ok = true, detail = "(n/a)")
        }

        return checks
    }

    private data class TextSample(
        val beatId: String,
        val field: String,
        val normalized: String,
    )

    private fun normalize(text: String): String {
        val decomposed = Normalizer.normalize(text.lowercase(Locale.ROOT), Normalizer.Form.NFD)
        val withoutMarks = decomposed.filter { Character.getType(it) != Character.NON_SPACING_MARK.toInt() }
        return withoutMarks
            .replace(NON_WORD, " ")
            .replace(WHITESPACE, " ")
            .trim()
    }

    private fun boundaryMatches(pattern: String, text: String): Boolean {
        if (pattern.isEmpty()) return false
        return Regex("\\b" + Regex.escape(pattern) + "\\b").containsMatchIn(text)
    }

    private fun legacySentences(text: String): List<String> =
        SENTENCE_SPLIT.split(text).map { it.trim() }.filter { it.isNotEmpty() }

    private fun countWords(text: String): Int {
        if (text.isBlank()) return 0
        return text.trim().split(WHITESPACE).filter { it.isNotEmpty() }.size
    }

    private fun hasNumber(normalized: String): Boolean {
        if (normalized.any { it in '0'..'9' }) return true
        return NUMBER_WORDS.any { boundaryMatches(it, normalized) }
    }

    private fun isClaim(normalized: String): Boolean =
        CLAIM_PATTERNS.any { Regex(it).containsMatchIn(normalized) }

    private fun format(value: Double, decimals: Int): String =
        String.format(Locale.ROOT, "%.${decimals}f", value)

    private companion object {
        val SALUDOS = listOf(
            "hola",
            "bienvenid",
            "que tal",
            "en este video",
            "hoy les",
            "les traigo",
            "empecemos",
            "buenas",
        )
        val TUTEO = listOf(
            "eres",
            "tienes",
            "puedes",
            "quieres",
            "debes",
            "piensas",
            "sabes",
            "hazlo",
            "dime",
            "comenta",
            "comparte",
            "suscribete",
            "dale like",
        )
        val NUMBER_WORDS = listOf(
            "dos",
            "tres",
            "cuatro",
            "cinco",
            "seis",
            "siete",
            "ocho",
            "nueve",
            "diez",
            "once",
            "doce",
            "quince",
            "veinte",
            "treinta",
            "cuarenta",
            "cincuenta",
            "sesenta",
            "setenta",
            "ochenta",
            "noventa",
            "cien",
            "mil",
        )
        val ORIGEN = listOf(
            "encuesta",
            "canal",
            "nuestro",
            "nuestra",
            "segun",
            "estudio",
            "investigacion",
            "fuente",
            "reporte",
            "datos de",
        )
        val CLAIM_PATTERNS = listOf(
            "\\d+\\s?%",
            "\\bde cada\\b",
            "\\bpor ciento\\b",
            "\\b(duplica|triplica|cuadruplica)\\b",
        )
        val DATO_ROLE = Regex("\\bdato")
        val NON_WORD = Regex("[^a-z0-9ñ%]+")
        val WHITESPACE = Regex("\\s+")
        val SENTENCE_SPLIT = Regex("[.!?:]+")
    }
}
