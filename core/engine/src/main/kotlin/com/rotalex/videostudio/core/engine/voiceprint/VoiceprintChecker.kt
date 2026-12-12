package com.rotalex.videostudio.core.engine.voiceprint

import com.charleskorn.kaml.Yaml
import com.charleskorn.kaml.YamlConfiguration
import com.rotalex.videostudio.core.domain.VoiceFinding
import com.rotalex.videostudio.core.domain.VoiceProbeRow
import com.rotalex.videostudio.core.engine.audio.WavAnalyzer
import com.rotalex.videostudio.core.engine.manifest.ManifestIndex
import java.nio.file.Files
import java.nio.file.Path
import java.text.Normalizer
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlin.math.round
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/**
 * One voice of the fingerprint catalogue (`voces.yml`).
 */
data class VoiceprintEntry(
    val zaiVoice: String,
    val speed: Double,
    val wpmEst: Int,
    val measuredDurationS: Double? = null,
)

/**
 * One account and its voice alias.
 */
data class VoiceprintAccount(
    val id: String,
    val voiceAlias: String,
)

/**
 * One package's declared voice fingerprint (from its manifest).
 */
data class VoicePackageInput(
    val slug: String,
    val account: String,
    val voiceId: String? = null,
    val zaiVoice: String? = null,
    val speed: Double? = null,
    val wpmEst: Double? = null,
)

/**
 * One script's planning wpm for drift detection.
 */
data class VoiceScriptInput(
    val slug: String,
    val account: String,
    val voiceWpm: Int? = null,
)

/** Outcome of one live synthesis attempt. */
sealed class SynthOutcome {
    object Ok : SynthOutcome()
    object RateLimited : SynthOutcome()
    object Timeout : SynthOutcome()
    data class Error(val message: String) : SynthOutcome()
}

/** Live TTS synthesis boundary for the probe. */
fun interface VoiceSynthProvider {
    fun synthesize(text: String, voiceId: String, speed: Double, outWav: Path): SynthOutcome
}

/** ASR transcription boundary for the probe round-trip. */
fun interface AsrProvider {
    fun transcribe(wav: Path): String
}

/** Delay boundary (tests inject a no-op). */
fun interface Sleeper {
    fun sleep(ms: Long)
}

/**
 * Production synthesis through the legacy `z-ai tts` CLI with the
 * same 429 detection and 120 s timeout as the legacy probe.
 */
class ProcessVoiceSynthProvider : VoiceSynthProvider {
    override fun synthesize(text: String, voiceId: String, speed: Double, outWav: Path): SynthOutcome {
        val process = try {
            ProcessBuilder("z-ai", "tts", "-i", text, "-o", outWav.toString(), "-v", voiceId, "-s", speed.toString(), "-f", "wav")
                .redirectErrorStream(false)
                .start()
        } catch (error: Exception) {
            val msg = error.message ?: error.toString()
            return if (RATE_PATTERN.containsMatchIn(msg)) SynthOutcome.RateLimited else SynthOutcome.Error(msg.take(120))
        }
        val finished = process.waitFor(120, TimeUnit.SECONDS)
        if (!finished) {
            process.destroyForcibly()
            return SynthOutcome.Timeout
        }
        if (process.exitValue() != 0) {
            val stderr = process.errorStream.bufferedReader().readText()
            val stdout = process.inputStream.bufferedReader().readText()
            val msg = (stderr.ifBlank { stdout }).trim()
            return if (RATE_PATTERN.containsMatchIn(msg)) {
                SynthOutcome.RateLimited
            } else {
                SynthOutcome.Error(msg.take(120))
            }
        }
        return SynthOutcome.Ok
    }

    companion object {
        private val RATE_PATTERN = Regex("429|rate|Too many", RegexOption.IGNORE_CASE)
    }
}

/** Production ASR through the legacy `z-ai asr` CLI. */
class ProcessAsrProvider : AsrProvider {
    override fun transcribe(wav: Path): String {
        val output = try {
            val process = ProcessBuilder("z-ai", "asr", "-f", wav.toString())
                .redirectErrorStream(false)
                .start()
            if (!process.waitFor(120, TimeUnit.SECONDS)) {
                process.destroyForcibly()
                return ""
            }
            process.inputStream.bufferedReader().readText()
        } catch (error: Exception) {
            return ""
        }
        val start = output.indexOf('{')
        val end = output.lastIndexOf('}')
        if (start < 0 || end <= start) return ""
        val root = runCatching {
            Json.parseToJsonElement(output.substring(start, end + 1)) as? JsonObject
        }.getOrNull() ?: return ""
        return (((root["text"]) as? JsonPrimitive)?.contentOrNull
            ?: ((root["result"]) as? JsonPrimitive)?.contentOrNull
            ?: "")
    }
}

/**
 * Voice fingerprint checker and live probe (legacy T18). The
 * check guards the per-account fingerprint trio (zai voice, speed,
 * planning wpm): alias existence (V1), uniqueness (V2), package
 * manifest equality (V3) and planning drift (V4). The probe
 * synthesizes the reference phrase per account, retries once when
 * out of band, stops on rate limiting, and optionally round-trips
 * ASR for an informative overlap score.
 */
class VoiceprintChecker(
    private val synthProvider: VoiceSynthProvider,
    private val asrProvider: AsrProvider? = null,
    private val sleeper: Sleeper = Sleeper { ms -> Thread.sleep(ms) },
    private val durationOf: (Path) -> Double = { path -> WavAnalyzer().analyze(path).durationS },
    private val yaml: Yaml = Yaml(
        configuration = YamlConfiguration(encodeDefaults = true, strictMode = false),
    ),
) {
    fun check(
        accounts: List<VoiceprintAccount>,
        voices: Map<String, VoiceprintEntry>,
        packages: List<VoicePackageInput>,
        scripts: List<VoiceScriptInput>,
    ): List<VoiceFinding> {
        val findings = mutableListOf<VoiceFinding>()
        fun finding(severity: String, rule: String, detail: String) {
            findings += VoiceFinding(severity, rule, detail)
        }

        val accountById = accounts.associateBy { it.id }
        val fingerprints = LinkedHashMap<Pair<String, Double>, MutableList<String>>()
        for (account in accounts) {
            val alias = voices[account.voiceAlias]
            if (alias == null) {
                finding(
                    "FAIL",
                    "V1-alias-existe",
                    "${account.id}: voice '${account.voiceAlias}' is not in voces.yml",
                )
                continue
            }
            fingerprints.getOrPut(alias.zaiVoice to alias.speed) { mutableListOf() } += account.id
        }
        for ((fingerprint, ids) in fingerprints) {
            if (ids.size > 1) {
                finding(
                    "AVISO",
                    "V2-huella-unica",
                    "${ids.joinToString(", ")} share fingerprint ${fingerprint.first}@${formatSpeed(fingerprint.second)} — they sound alike",
                )
            }
        }

        for (pkg in packages) {
            val account = accountById[pkg.account] ?: continue
            val alias = voices[account.voiceAlias] ?: continue
            val checks = listOf<Triple<String, Any?, Any?>>(
                Triple("vozId", pkg.voiceId, account.voiceAlias),
                Triple("zai_voice", pkg.zaiVoice, alias.zaiVoice),
                Triple("speed", pkg.speed, alias.speed),
                Triple("wpm_est", pkg.wpmEst, alias.wpmEst),
            )
            for ((field, actual, expected) in checks) {
                if (!valuesEqual(actual, expected)) {
                    finding(
                        "FAIL",
                        "V3-paquete-huella",
                        "salidas/${pkg.slug}: voice.$field=${formatValue(actual)} != " +
                            formatValue(expected) + " (fingerprint of ${pkg.account})",
                    )
                }
            }
        }

        for (script in scripts) {
            val account = accountById[script.account] ?: continue
            val alias = voices[account.voiceAlias] ?: continue
            val planned = script.voiceWpm ?: continue
            if (abs(planned - alias.wpmEst) > DRIFT_WPM_THRESHOLD) {
                finding(
                    "AVISO",
                    "V4-drift-wpm",
                    "${script.slug}: script plans at $planned wpm, the account at ${alias.wpmEst} " +
                        "(${account.voiceAlias}) — review before re-synthesizing",
                )
            }
        }
        return findings
    }

    private fun valuesEqual(actual: Any?, expected: Any?): Boolean = when {
        actual is Number && expected is Number -> actual.toDouble() == expected.toDouble()
        actual is String && expected is String -> actual == expected
        actual == null -> expected == null
        else -> actual.toString() == expected.toString()
    }

    private fun formatValue(value: Any?): String = when (value) {
        null -> "null"
        is Double -> formatSpeed(value)
        else -> value.toString()
    }

    /**
     * Live probe: synthesize the reference phrase per account with
     * its fingerprint, retry once when out of the ±25% band, stop
     * everything on rate limiting. Returns rows plus the
     * rate-limited flag (legacy exit 3 / 1 semantics in the CLI).
     */
    fun probe(
        accounts: List<VoiceprintAccount>,
        voices: Map<String, VoiceprintEntry>,
        referencePhrase: String,
        tmpDir: Path,
        delayMs: Long = DEFAULT_DELAY_MS,
        withAsr: Boolean = false,
    ): Pair<List<VoiceProbeRow>, Boolean> {
        Files.createDirectories(tmpDir)
        val rows = mutableListOf<VoiceProbeRow>()
        var rateLimited = false
        for (account in accounts) {
            val alias = voices[account.voiceAlias] ?: continue
            val calibrated = alias.measuredDurationS ?: 0.0
            val wav = tmpDir.resolve("${account.id}.wav")
            var duration: Double? = null
            var detail = ""
            var attempts = 0
            while (attempts < 2) {
                attempts++
                when (val outcome = synthProvider.synthesize(referencePhrase, alias.zaiVoice, alias.speed, wav)) {
                    is SynthOutcome.Ok -> {
                        duration = runCatching { durationOf(wav) }.getOrNull()
                        if (duration != null &&
                            duration >= BAND_LOW * calibrated && duration <= BAND_HIGH * calibrated
                        ) {
                            break
                        }
                        if (attempts == 1) {
                            System.err.println(
                                "  ${account.id}: duration ${duration ?: "?"}s out of band " +
                                    "(calibrated ${calibrated}s) — re-synthesizing...",
                            )
                        }
                    }
                    is SynthOutcome.RateLimited -> {
                        rateLimited = true
                        detail = "TTS rate limit"
                        break
                    }
                    is SynthOutcome.Timeout -> {
                        detail = "synthesis timeout"
                        break
                    }
                    is SynthOutcome.Error -> {
                        detail = outcome.message.take(120)
                        break
                    }
                }
                if (attempts < 2) sleeper.sleep(delayMs)
            }
            if (rateLimited) break

            val row = when {
                duration != null -> {
                    val inBand = duration >= BAND_LOW * calibrated && duration <= BAND_HIGH * calibrated
                    var asrOverlap: Double? = null
                    var asrText = ""
                    if (withAsr && asrProvider != null) {
                        asrText = asrProvider.transcribe(wav)
                        asrOverlap = overlap(referencePhrase, asrText)
                    }
                    VoiceProbeRow(
                        account = account.id,
                        voiceId = alias.zaiVoice,
                        speed = alias.speed,
                        calibratedS = calibrated,
                        durationS = round3(duration),
                        state = if (inBand) "IN_BAND" else "OUT_OF_BAND",
                        asrOverlap = asrOverlap,
                        asrText = asrText.take(80),
                    )
                }
                detail.isNotEmpty() -> VoiceProbeRow(
                    account = account.id,
                    voiceId = alias.zaiVoice,
                    speed = alias.speed,
                    calibratedS = calibrated,
                    state = "ERROR",
                    detail = detail,
                )
                else -> VoiceProbeRow(
                    account = account.id,
                    voiceId = alias.zaiVoice,
                    speed = alias.speed,
                    calibratedS = calibrated,
                    state = "NO_SYNTHESIS",
                )
            }
            rows += row
            sleeper.sleep(delayMs)
        }
        return rows to rateLimited
    }

    /** Word-overlap coefficient between reference and ASR text (legacy `overlap`). */
    fun overlap(reference: String, text: String): Double {
        val refTokens = legacyNormalize(reference).split(" ").filter { it.isNotEmpty() }.toSet()
        if (refTokens.isEmpty()) return 0.0
        val textTokens = legacyNormalize(text).split(" ").filter { it.isNotEmpty() }.toSet()
        return round3(refTokens.intersect(textTokens).size.toDouble() / refTokens.size)
    }

    /** Legacy local normalizer: lowercase, strip accents, non `[a-z0-9 ]` to space. */
    fun legacyNormalize(text: String): String {
        val decomposed = Normalizer.normalize(text.lowercase(), Normalizer.Form.NFD)
        val withoutMarks = decomposed.filter { Character.getType(it) != Character.NON_SPACING_MARK.toInt() }
        return withoutMarks.replace(Regex("[^a-z0-9 ]+"), " ").trim()
    }

    /** Parses the fingerprint catalogue (voices + measurements reference). */
    fun parseCatalog(text: String): Pair<Map<String, VoiceprintEntry>, String> {
        val parsed = yaml.decodeFromString<LegacyVoces>(text)
        val voices = parsed.voces.mapValues { (_, voice) ->
            VoiceprintEntry(
                zaiVoice = voice.zaiVoice ?: "",
                speed = voice.speed ?: 0.0,
                wpmEst = voice.wpmEst ?: 0,
                measuredDurationS = voice.medido?.duracionS,
            )
        }
        return voices to (parsed.mediciones?.referencia ?: "")
    }

    /** Loads the catalogue from the payload file when present, else the bundled resource. */
    fun loadCatalog(payloadRoot: Path): Pair<Map<String, VoiceprintEntry>, String> {
        val payloadFile = payloadRoot.resolve("skills").resolve("colab-farm").resolve("voces.yml")
        val text = if (Files.isRegularFile(payloadFile)) {
            Files.readString(payloadFile)
        } else {
            javaClass.getResourceAsStream(BUNDLED_RESOURCE)?.bufferedReader()?.use { it.readText() }
                ?: error("Bundled voices resource not found: $BUNDLED_RESOURCE")
        }
        return parseCatalog(text)
    }

    @Serializable
    private data class LegacyVoces(
        val voces: Map<String, LegacyVoice> = emptyMap(),
        val mediciones: LegacyMediciones? = null,
    )

    @Serializable
    private data class LegacyVoice(
        @SerialName("zai_voice") val zaiVoice: String? = null,
        val speed: Double? = null,
        @SerialName("wpm_est") val wpmEst: Int? = null,
        val medido: LegacyMedido? = null,
    )

    @Serializable
    private data class LegacyMedido(
        @SerialName("duracion_s") val duracionS: Double? = null,
    )

    @Serializable
    private data class LegacyMediciones(
        val referencia: String = "",
    )

    companion object {
        const val BUNDLED_RESOURCE = "/voices/voces.yml"
        const val DRIFT_WPM_THRESHOLD = 10
        const val BAND_LOW = 0.75
        const val BAND_HIGH = 1.25
        const val DEFAULT_DELAY_MS = 8000L

        private fun formatSpeed(speed: Double): String {
            val scaled = round(speed * 100).toInt()
            val whole = scaled / 100
            val fraction = scaled % 100
            return if (fraction == 0) "$whole.0"
            else if (fraction % 10 == 0) "$whole.${fraction / 10}"
            else "$whole.${fraction.toString().padStart(2, '0')}"
        }

        private fun round3(value: Double): Double = round(value * 1000) / 1000
    }
}
