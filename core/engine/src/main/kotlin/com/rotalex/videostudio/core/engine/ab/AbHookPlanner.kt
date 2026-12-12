package com.rotalex.videostudio.core.engine.ab

import com.charleskorn.kaml.Yaml
import com.charleskorn.kaml.YamlConfiguration
import com.rotalex.videostudio.core.domain.AbExperiment
import com.rotalex.videostudio.core.domain.AbFinding
import com.rotalex.videostudio.core.domain.AbHookCheck
import com.rotalex.videostudio.core.domain.AbHookVariant
import com.rotalex.videostudio.core.domain.AbReport
import com.rotalex.videostudio.core.domain.AbSummary
import com.rotalex.videostudio.core.domain.Script
import com.rotalex.videostudio.core.domain.WordList
import com.rotalex.videostudio.core.engine.script.WordFilter
import com.rotalex.videostudio.core.engine.script.WordText
import com.rotalex.videostudio.core.engine.script.normalizeLegacyText
import java.nio.file.Files
import java.nio.file.Path
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString

/**
 * One official script as the A/B planner consumes it.
 */
data class HookScriptInput(
    val slug: String,
    val account: String,
    val fileName: String,
    val script: Script,
)

/**
 * The bible essentials a hook check needs (legacy T14 fields).
 */
data class HookBibleInput(
    val forbiddenPhrases: List<String> = emptyList(),
    val avoidedVocab: List<String> = emptyList(),
    val maxWords: Int? = null,
)

/**
 * A/B hook experiments (legacy T26): for every official script,
 * propose up to two validated variant hooks taken from other
 * scripts of the same account first, then cross-account (flagged
 * `crossVoice`). Every candidate is checked against the word
 * filter (T13) and the target account bible (T14) before being
 * proposed; blocked candidates never surface. Variant packages can
 * be written outside `guiones/` with [variantScriptYaml].
 */
class AbHookPlanner(
    private val wordList: WordList,
    private val yaml: Yaml = Yaml(
        configuration = YamlConfiguration(encodeDefaults = true, strictMode = false),
    ),
) {
    /** The hook of a script: the voice of its first beat. */
    fun hookOf(script: Script): String =
        script.beats.firstOrNull()?.voice ?: ""

    /**
     * Checks one candidate text in an account voice: blocking word
     * filter terms, forbidden phrases and avoided vocabulary
     * (normalized substring matching) and the bible word limit.
     */
    fun check(text: String, account: String, bible: HookBibleInput): AbHookCheck {
        val normalized = normalizeLegacyText(text)
        val blocking = WordFilter(wordList)
            .scanTexts("", account, listOf(WordText(beat = "-", field = "voice", text = text)))
            .filter { it.severity == "blocking" }
            .map { it.term }
        val forbidden = bible.forbiddenPhrases.filter { phrase ->
            normalizeLegacyText(phrase).let { it.isNotEmpty() && it in normalized }
        }
        val avoided = bible.avoidedVocab.filter { vocab ->
            normalizeLegacyText(vocab).let { it.isNotEmpty() && it in normalized }
        }
        val words = text.split(WHITESPACE).count { it.isNotEmpty() }
        val lengthOk = words <= (bible.maxWords ?: MAX_WORDS_FALLBACK)
        return AbHookCheck(
            blockingTerms = blocking,
            forbiddenPhrases = forbidden,
            avoidedVocab = avoided,
            lengthOk = lengthOk,
            words = words,
            ok = blocking.isEmpty() && forbidden.isEmpty() && avoided.isEmpty() && lengthOk,
        )
    }

    /**
     * Builds the experiments: per script, up to [MAX_VARIANTS]
     * validated candidates (same account by slug order, then
     * cross-account), deduplicated by text. Cross-voice variants
     * and empty pools produce `AB1`/`AB2` avisos.
     */
    fun plan(
        scripts: List<HookScriptInput>,
        bibleOf: (account: String) -> HookBibleInput,
    ): Pair<List<AbExperiment>, List<AbFinding>> {
        val hooksByAccount = scripts
            .mapNotNull { input ->
                val hook = hookOf(input.script)
                if (hook.isBlank()) null else Triple(input.account, input.slug, hook)
            }
            .groupBy({ it.first }, { it.second to it.third })

        val findings = mutableListOf<AbFinding>()
        val experiments = scripts.map { input ->
            val variants = chooseCandidates(
                hooksByAccount = hooksByAccount,
                slug = input.slug,
                account = input.account,
                bibleOf = bibleOf,
            )
            for (variant in variants) {
                if (variant.crossVoice) {
                    findings += AbFinding(
                        severity = "AVISO",
                        rule = "AB1-cruza-voz",
                        detail = "${input.slug}: variant from ${variant.origin} is from another " +
                            "account — validate against the ${input.account} bible before baking",
                    )
                }
            }
            if (variants.isEmpty()) {
                findings += AbFinding(
                    severity = "AVISO",
                    rule = "AB2-sin-pool",
                    detail = "${input.slug}: no valid variants — hook pool is small; " +
                        "add scripts or use the manual vault",
                )
            }
            AbExperiment(
                slug = input.slug,
                account = input.account,
                original = hookOf(input.script),
                variants = variants,
            )
        }
        return experiments to findings
    }

    private fun chooseCandidates(
        hooksByAccount: Map<String, List<Pair<String, String>>>,
        slug: String,
        account: String,
        bibleOf: (String) -> HookBibleInput,
    ): List<AbHookVariant> {
        val own = hooksByAccount[account].orEmpty()
            .sortedBy { it.first }
            .filter { it.first != slug }
        val crossed = hooksByAccount.entries
            .sortedBy { it.key }
            .filter { it.key != account }
            .flatMap { (_, hooks) -> hooks.sortedBy { it.first } }
            .filter { it.first != slug }

        val bible = bibleOf(account)
        val out = mutableListOf<AbHookVariant>()
        for ((crossVoice, pool) in listOf(false to own, true to crossed)) {
            for ((origin, text) in pool) {
                if (out.size >= MAX_VARIANTS) break
                if (out.any { it.text == text }) continue
                val verdict = check(text, account, bible)
                if (!verdict.ok) continue
                out += AbHookVariant(
                    text = text,
                    origin = origin,
                    crossVoice = crossVoice,
                    checks = verdict,
                )
            }
            if (out.size >= MAX_VARIANTS) break
        }
        return out
    }

    fun report(
        scripts: List<HookScriptInput>,
        bibleOf: (account: String) -> HookBibleInput,
    ): AbReport {
        val (experiments, findings) = plan(scripts, bibleOf)
        return AbReport(
            summary = AbSummary(
                scripts = experiments.size,
                withVariants = experiments.count { it.variants.isNotEmpty() },
                totalVariants = experiments.sumOf { it.variants.size },
            ),
            experiments = experiments,
            findings = findings,
        )
    }

    /**
     * Renders the variant script in the legacy YAML shape: the
     * official script with the first beat voice replaced and the
     * `ab` experiment block declared.
     */
    fun variantScriptYaml(
        source: Script,
        slug: String,
        variantNumber: Int,
        variant: AbHookVariant,
    ): String {
        val beats = source.beats.mapIndexed { index, beat ->
            LegacyBeatWrite(
                id = beat.id,
                rol = beat.role,
                tIn = beat.tIn,
                tOut = beat.tOut,
                onScreen = beat.onScreen,
                stack = beat.stack,
                onText = beat.onText,
                voz = if (index == 0) variant.text else beat.voice,
                brollCue = beat.brollCue,
                broll = beat.broll,
            )
        }
        val file = LegacyScriptWrite(
            estilo = source.style,
            cuenta = source.account,
            duracion = source.duration,
            vozWpm = source.voiceWpm,
            tema = source.topic,
            beats = beats,
            ab = LegacyAbWrite(
                experimento = slug,
                variante = variantNumber,
                hookOrigen = variant.origin,
                hookTexto = variant.text,
                nota = "A/B variant — publish separately; the winner gets baked into " +
                    "the official script (vault T21 does not apply: declared temporary reuse)",
            ),
        )
        return yaml.encodeToString(file)
    }

    /** `<stem>-ab<N>.yaml` variant file name for a source script file. */
    fun variantFileName(sourceFileName: String, variantNumber: Int): String {
        val stem = sourceFileName
            .removeSuffix(".yaml")
            .removeSuffix(".yml")
            .removePrefix("guion-")
        return "guion-$stem-ab$variantNumber.yaml"
    }

    /**
     * Reads the legacy bible essentials of an account from
     * `fabrica-guiones/biblias/<cuenta>.yml`; null when absent.
     */
    fun readLegacyBible(payloadRoot: Path, accountId: String): HookBibleInput? {
        val file = payloadRoot.resolve("fabrica-guiones").resolve("biblias")
            .resolve("$accountId.yml")
        if (!Files.isRegularFile(file)) return null
        val bible = runCatching {
            yaml.decodeFromString<LegacyBibleFile>(Files.readString(file))
        }.getOrNull() ?: return null
        return HookBibleInput(
            forbiddenPhrases = bible.frasesProhibidas ?: emptyList(),
            avoidedVocab = bible.vocabEvitado ?: emptyList(),
            maxWords = bible.maxPalabras,
        )
    }

    @Serializable
    private data class LegacyBibleFile(
        @SerialName("frases_prohibidas") val frasesProhibidas: List<String>? = null,
        @SerialName("vocab_evitado") val vocabEvitado: List<String>? = null,
        @SerialName("max_palabras") val maxPalabras: Int? = null,
    )

    @Serializable
    private data class LegacyScriptWrite(
        val estilo: String,
        val cuenta: String = "",
        val duracion: Double? = null,
        @SerialName("voz_wpm") val vozWpm: Int? = null,
        val tema: String = "",
        val beats: List<LegacyBeatWrite> = emptyList(),
        val ab: LegacyAbWrite,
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
    )

    @Serializable
    private data class LegacyAbWrite(
        val experimento: String,
        val variante: Int,
        @SerialName("hook_origen") val hookOrigen: String,
        @SerialName("hook_texto") val hookTexto: String,
        val nota: String,
    )

    companion object {
        const val MAX_VARIANTS = 2
        const val MAX_WORDS_FALLBACK = 18
        private val WHITESPACE = Regex("\\s+")
    }
}
