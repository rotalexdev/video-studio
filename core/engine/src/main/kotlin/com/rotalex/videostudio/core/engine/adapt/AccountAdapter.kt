package com.rotalex.videostudio.core.engine.adapt

import com.charleskorn.kaml.Yaml
import com.charleskorn.kaml.YamlConfiguration
import com.rotalex.videostudio.core.domain.AdaptationFeasibility
import com.rotalex.videostudio.core.domain.AdaptationFinding
import com.rotalex.videostudio.core.domain.AdaptationReport
import com.rotalex.videostudio.core.domain.AdaptationSummary
import com.rotalex.videostudio.core.domain.BeatReview
import com.rotalex.videostudio.core.domain.Script
import com.rotalex.videostudio.core.domain.VaultItem
import com.rotalex.videostudio.core.domain.WordList
import com.rotalex.videostudio.core.engine.ab.AbHookPlanner
import com.rotalex.videostudio.core.engine.ab.HookBibleInput
import com.rotalex.videostudio.core.engine.ab.HookScriptInput
import com.rotalex.videostudio.core.engine.script.WordFilter
import com.rotalex.videostudio.core.engine.script.WordText
import com.rotalex.videostudio.core.engine.script.normalizeLegacyText
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString

/**
 * Cross-account adapter (legacy T32): drafts a script's version in
 * another account's voice — mechanically. The destination CTA (the
 * most-used validated CTA of the destination vault, T21) replaces
 * the origin CTA beat; every beat is reviewed against the
 * destination bible (T14) and word filter (T13) and flagged for the
 * operator instead of being rewritten silently. Drafts never enter
 * `guiones/` until a human reviews them.
 */
class AccountAdapter(
    private val wordList: WordList,
    private val yaml: Yaml = Yaml(
        configuration = YamlConfiguration(encodeDefaults = true, strictMode = false),
    ),
) {
    private val hookPlanner = AbHookPlanner(wordList, yaml)

    /**
     * Reviews one beat voice text against the destination bible and
     * filter whitelist, producing the legacy `revisar` flags.
     */
    fun reviewText(text: String, account: String, bible: HookBibleInput): BeatReview {
        val verdict = hookPlanner.check(text, account, bible)
        val flags = mutableListOf<String>()
        if (verdict.blockingTerms.isNotEmpty()) {
            flags += "blocking filter (T13)"
        }
        if (verdict.avoidedVocab.isNotEmpty()) {
            flags += "vocabulary avoided by the bible: ${verdict.avoidedVocab.joinToString(", ")}"
        }
        if (verdict.forbiddenPhrases.isNotEmpty()) {
            flags += "phrases forbidden by the bible: ${verdict.forbiddenPhrases.joinToString(", ")}"
        }
        return BeatReview(
            beatId = "",
            flags = flags,
            blockingTerms = verdict.blockingTerms,
            avoidedVocab = verdict.avoidedVocab,
            forbiddenPhrases = verdict.forbiddenPhrases,
        )
    }

    /**
     * The destination CTA candidate: the most-used validated CTA of
     * the destination account (most sources, then normalized text).
     */
    fun ctaOfDestination(items: List<VaultItem>, destination: String): VaultItem? =
        items
            .filter { it.account == destination && it.type == "cta" && it.text.isNotBlank() }
            .sortedWith(
                compareByDescending<VaultItem> { it.sources.size }
                    .thenBy { normalizeLegacyText(it.text) },
            )
            .firstOrNull()

    /**
     * Feasibility matrix origin→destination: beats to review against
     * the destination bible and whether a destination CTA exists.
     */
    fun feasibility(
        scripts: List<HookScriptInput>,
        accounts: List<String>,
        vaultItems: List<VaultItem>,
        bibleOf: (account: String) -> HookBibleInput,
    ): List<AdaptationFeasibility> {
        val rows = mutableListOf<AdaptationFeasibility>()
        for (input in scripts) {
            for (destination in accounts) {
                if (destination == input.account) continue
                val bible = bibleOf(destination)
                var conflicts = 0
                for (beat in input.script.beats) {
                    if (reviewText(beat.voice, destination, bible).flags.isNotEmpty()) {
                        conflicts++
                    }
                }
                val cta = ctaOfDestination(vaultItems, destination)
                rows += AdaptationFeasibility(
                    origin = input.slug,
                    originAccount = input.account,
                    destination = destination,
                    beats = input.script.beats.size,
                    beatsToReview = conflicts,
                    destinationCtaAvailable = cta != null,
                    destinationCtaText = cta?.text ?: "",
                    verdict = when {
                        conflicts == 0 && cta != null -> "clean"
                        cta != null -> "needs-review"
                        else -> "no-cta-in-vault"
                    },
                )
            }
        }
        return rows
    }

    /**
     * Renders the adaptation draft YAML: destination account, CTA
     * beat replaced by the destination vault CTA (when available),
     * `adaptacion` block with per-beat review flags.
     */
    fun draftYaml(
        source: Script,
        originSlug: String,
        destination: String,
        dateIso: String,
        reviewsByBeat: Map<String, BeatReview>,
        destinationCta: VaultItem?,
    ): String {
        val beats = source.beats.map { beat ->
            LegacyBeatWrite(
                id = beat.id,
                rol = beat.role,
                tIn = beat.tIn,
                tOut = beat.tOut,
                onScreen = beat.onScreen,
                stack = beat.stack,
                onText = beat.onText,
                voz = beat.voice,
                brollCue = beat.brollCue,
                broll = beat.broll,
            )
        }.toMutableList()
        if (destinationCta != null) {
            val ctaIndex = beats.indexOfLast { beat ->
                beat.rol.lowercase() == "cta" || beat.id == "cta"
            }
            if (ctaIndex >= 0) {
                beats[ctaIndex] = beats[ctaIndex].copy(
                    voz = destinationCta.text,
                    ctaOrigen = "vault:$destination",
                )
            }
        }
        val file = LegacyScriptWrite(
            estilo = source.style,
            cuenta = destination,
            duracion = source.duration,
            vozWpm = source.voiceWpm,
            tema = source.topic,
            beats = beats,
            adaptacion = LegacyAdaptationWrite(
                estado = "draft-adaptation",
                origenSlug = originSlug,
                origenCuenta = source.account,
                destino = destination,
                fecha = dateIso,
                nota = "mechanical draft: voice pending rewrite against the destination " +
                    "bible; NEVER enters guiones/ without review",
                beatsARevisar = reviewsByBeat
                    .filterValues { it.flags.isNotEmpty() }
                    .mapValues { it.value.flags },
            ),
        )
        return yaml.encodeToString(file)
    }

    /**
     * Final blocking-term verification of a draft (all beat voices
     * joined, destination whitelist).
     */
    fun blockingTermsOfDraft(script: Script, destination: String): List<String> {
        val joined = script.beats.joinToString(" ") { it.voice }
        return WordFilter(wordList)
            .scanTexts("", destination, listOf(WordText(beat = "-", field = "voice", text = joined)))
            .filter { it.severity == "blocking" }
            .map { it.term }
            .distinct()
    }

    /** Draft file name: `guion-<stem-before-underscore>-<destination>.yaml`. */
    fun draftFileName(sourceFileName: String, destination: String): String {
        val stem = sourceFileName
            .removeSuffix(".yaml")
            .removeSuffix(".yml")
            .removePrefix("guion-")
        val base = stem.substringBefore("_", stem)
        return "guion-$base-$destination.yaml"
    }

    /**
     * Per-beat reviews of a script in a destination voice.
     */
    fun reviewBeats(
        script: Script,
        destination: String,
        bible: HookBibleInput,
    ): Map<String, BeatReview> =
        script.beats.associate { beat ->
            beat.id to reviewText(beat.voice, destination, bible).copy(beatId = beat.id)
        }

    fun report(
        feasibility: List<AdaptationFeasibility>,
        writtenFiles: List<String>,
        findings: List<AdaptationFinding>,
    ): AdaptationReport {
        val fails = findings.count { it.severity == "FAIL" }
        return AdaptationReport(
            summary = AdaptationSummary(
                pairs = feasibility.size,
                clean = feasibility.count { it.verdict == "clean" },
                needsReview = feasibility.count { it.verdict == "needs-review" },
                written = writtenFiles.size,
                fails = fails,
                warnings = findings.size - fails,
            ),
            feasibility = feasibility,
            writtenFiles = writtenFiles,
            findings = findings,
        )
    }

    @Serializable
    private data class LegacyScriptWrite(
        val estilo: String,
        val cuenta: String = "",
        val duracion: Double? = null,
        @SerialName("voz_wpm") val vozWpm: Int? = null,
        val tema: String = "",
        val beats: List<LegacyBeatWrite> = emptyList(),
        val adaptacion: LegacyAdaptationWrite,
    )

    @Serializable
    private data class LegacyBeatWrite(
        val id: String = "",
        val rol: String = "",
        @SerialName("t_in") val tIn: Double = 0.0,
        @SerialName("t_out") val tOut: Double = 0.0,
        @SerialName("on_screen") val onScreen: String? = null,
        val stack: List<String> = emptyList(),
        @SerialName("on_text") val onText: String = "",
        val voz: String = "",
        @SerialName("broll_cue") val brollCue: String? = null,
        val broll: Boolean? = null,
        @SerialName("cta_origen") val ctaOrigen: String? = null,
    )

    @Serializable
    private data class LegacyAdaptationWrite(
        val estado: String,
        @SerialName("origen_slug") val origenSlug: String,
        @SerialName("origen_cuenta") val origenCuenta: String,
        val destino: String,
        val fecha: String,
        val nota: String,
        @SerialName("beats_a_revisar") val beatsARevisar: Map<String, List<String>> = emptyMap(),
    )
}
