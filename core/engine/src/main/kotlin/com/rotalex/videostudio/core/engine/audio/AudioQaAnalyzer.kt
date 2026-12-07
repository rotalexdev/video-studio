package com.rotalex.videostudio.core.engine.audio

import com.charleskorn.kaml.Yaml
import com.charleskorn.kaml.YamlConfiguration
import com.rotalex.videostudio.core.domain.AudioBeatStats
import com.rotalex.videostudio.core.domain.AudioPackageQa
import com.rotalex.videostudio.core.domain.AudioQaFinding
import com.rotalex.videostudio.core.domain.AudioQaReport
import com.rotalex.videostudio.core.engine.script.LegacyScriptReader
import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest
import java.util.Locale
import kotlin.math.abs
import kotlin.math.pow
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull

/**
 * Package-level audio QA mirroring the legacy `qa_audio.py` (T28):
 * A1 integrity/tolerance, A2 autocalibrated truncation, A3 abrupt cut,
 * A4 clipping, A5 tail silence — over the packages in `salidas/` whose
 * manifest script hash is current (all of them with [includeStale]).
 *
 * Operator exceptions from `reportes/qa_audio_excepciones.yml`
 * downgrade matching FAILs to ACCEPTED, keeping the note.
 */
class AudioQaAnalyzer(
    private val wavAnalyzer: WavAnalyzer = WavAnalyzer(),
    private val yaml: Yaml = Yaml(
        configuration = YamlConfiguration(encodeDefaults = true, strictMode = false),
    ),
) {
    fun analyze(payload: Path, includeStale: Boolean = false): AudioQaReport {
        val salidasDir = payload.resolve("salidas")
        val guionesDir = payload.resolve("guiones")
        val exceptions = loadExceptions(payload.resolve("reportes").resolve("qa_audio_excepciones.yml"))

        val packages = mutableListOf<AudioPackageQa>()
        val findings = mutableListOf<AudioQaFinding>()

        if (Files.isDirectory(salidasDir)) {
            val packageDirs = Files.list(salidasDir).use { stream ->
                stream.filter { Files.isDirectory(it) }.sorted().toList()
            }
            for (packageDir in packageDirs) {
                val manifestPath = packageDir.resolve("manifest.json")
                if (!Files.isRegularFile(manifestPath)) continue
                val manifest = try {
                    Json.parseToJsonElement(Files.readString(manifestPath)) as? JsonObject
                } catch (error: SerializationException) {
                    null
                } ?: continue

                val guion = manifest["guion"] as? JsonObject
                val guionFile = guion.stringField("file")
                val manifestSha = guion.stringField("sha256")
                val guionPath = if (guionFile.isNotEmpty()) guionesDir.resolve(guionFile) else null
                val current = guionPath != null &&
                    Files.isRegularFile(guionPath) &&
                    manifestSha.isNotEmpty() &&
                    sha256(guionPath) == manifestSha
                if (!current && !includeStale) continue

                val (packageFindings, beats, state) = analyzePackage(packageDir, manifest)
                val resolved = packageFindings.map { finding ->
                    if (finding.severity == "FAIL") {
                        val exception = acceptException(finding, exceptions)
                        if (exception != null) {
                            finding.copy(
                                severity = "ACCEPTED",
                                note = exception.nota?.trim()?.ifEmpty { null },
                            )
                        } else {
                            finding
                        }
                    } else {
                        finding
                    }
                }
                val finalState = when {
                    resolved.any { it.severity == "FAIL" } -> "FAIL"
                    state == "FAIL" -> "OK-accepted"
                    else -> "OK"
                }
                packages += AudioPackageQa(
                    pkg = packageDir.fileName.toString(),
                    current = current,
                    state = finalState,
                    beats = beats,
                )
                findings += resolved
            }
        }

        val fails = findings.count { it.severity == "FAIL" }
        val accepted = findings.count { it.severity == "ACCEPTED" }
        return AudioQaReport(
            packages = packages,
            findings = findings,
            packageCount = packages.size,
            beatCount = packages.sumOf { it.beats.size },
            fails = fails,
            accepted = accepted,
            warnings = findings.size - fails - accepted,
        )
    }

    private data class PackageResult(
        val findings: List<AudioQaFinding>,
        val beats: List<AudioBeatStats>,
        val state: String,
    )

    private fun analyzePackage(packageDir: Path, manifest: JsonObject): PackageResult {
        val pkgName = packageDir.fileName.toString()
        val findingList = mutableListOf<AudioQaFinding>()
        val vozManifest = manifest["voz"] as? JsonObject
        val wpmDeclared = vozManifest.doubleField("wpm_est") ?: 150.0
        val perBeat = ((manifest["audio"] as? JsonObject)?.get("per_beat") as? JsonObject)
            ?: JsonObject(emptyMap())

        val replanVoices = loadReplanVoices(packageDir.resolve("guion-replanado.yaml"))

        data class BeatWork(
            val stats: com.rotalex.videostudio.core.domain.WavStats,
            val manifestDuration: Double?,
            val wavPath: Path,
        )

        val analyzed = linkedMapOf<String, BeatWork>()
        var sumWords = 0
        var sumDuration = 0.0
        for ((beatId, rawEntry) in perBeat.entries.sortedBy { it.key }) {
            val entry = rawEntry as? JsonObject ?: continue
            val wavRelative = entry.stringField("wav")
            if (wavRelative.isEmpty()) continue
            val wavPath = packageDir.resolve(wavRelative)
            if (!Files.isRegularFile(wavPath)) {
                findingList += AudioQaFinding(
                    severity = "FAIL",
                    rule = "A1-falta",
                    detail = "$pkgName/$beatId: $wavRelative does not exist",
                )
                continue
            }
            val stats = try {
                wavAnalyzer.analyze(wavPath)
            } catch (error: IllegalArgumentException) {
                findingList += AudioQaFinding(
                    severity = "FAIL",
                    rule = "A1-formato",
                    detail = "$pkgName/$beatId: ${error.message}",
                )
                continue
            }
            analyzed[beatId] = BeatWork(stats, entry.doubleField("duracion_s"), wavPath)
            val words = wordCount(replanVoices[beatId].orEmpty())
            if (words > 0) {
                sumWords += words
                sumDuration += stats.durationS
            }
        }

        val effectiveWpm = if (sumDuration > 0) sumWords / sumDuration * 60.0 else wpmDeclared
        val drift = if (wpmDeclared != 0.0) effectiveWpm / wpmDeclared - 1.0 else 0.0
        if (abs(drift) > DRIFT_WPM) {
            findingList += AudioQaFinding(
                severity = "WARN",
                rule = "A2b-velocidad",
                detail = "$pkgName: effective wpm ${format(effectiveWpm, 0)} vs declared " +
                    "${format(wpmDeclared, 0)} (${formatPercentSigned(drift)}) — see voiceprint (T18)",
            )
        }

        val beats = mutableListOf<AudioBeatStats>()
        for ((beatId, work) in analyzed.entries.sortedBy { it.key }) {
            val stats = work.stats
            val manifestDuration = work.manifestDuration
            if (manifestDuration != null && abs(manifestDuration - stats.durationS) > TOL_DUR) {
                findingList += AudioQaFinding(
                    severity = "FAIL",
                    rule = "A1-integridad",
                    detail = "$pkgName/$beatId: wav ${stats.durationS}s vs manifest ${manifestDuration}s",
                )
            }

            val words = wordCount(replanVoices[beatId].orEmpty())
            var ratio: Double? = null
            if (words >= MIN_WORDS && effectiveWpm > 0) {
                val expected = words / effectiveWpm * 60.0
                val currentRatio = if (expected > 0) stats.durationS / expected else 1.0
                ratio = currentRatio
                when {
                    currentRatio < PCT_TRUNC_FAIL -> findingList += AudioQaFinding(
                        severity = "FAIL",
                        rule = "A2-truncado",
                        detail = "$pkgName/$beatId: ${stats.durationS}s = ${formatPercent(currentRatio)} " +
                            "of expected (${format(expected, 1)}s at ${format(effectiveWpm, 0)} wpm) — " +
                            "truncated synthesis, re-synthesize",
                    )
                    currentRatio < PCT_TRUNC_AVISO -> findingList += AudioQaFinding(
                        severity = "WARN",
                        rule = "A2-corto",
                        detail = "$pkgName/$beatId: ${stats.durationS}s = ${formatPercent(currentRatio)} of expected",
                    )
                }
            }

            if (stats.rmsFinRatio > FS_CORTE && stats.tailSilencePct < 10.0) {
                findingList += AudioQaFinding(
                    severity = "WARN",
                    rule = "A3-corte",
                    detail = "$pkgName/$beatId: ends with energy " +
                        "(${formatPercent(stats.rmsFinRatio)} of RMS) — possible abrupt cut",
                )
            }

            if (stats.peak >= CLIP_LEVEL) {
                findingList += AudioQaFinding(
                    severity = "FAIL",
                    rule = "A4-clip",
                    detail = "$pkgName/$beatId: peak ${stats.peakDbfs} dBFS (>= 98% full scale)",
                )
            }

            beats += AudioBeatStats(
                id = beatId,
                durationS = stats.durationS,
                peak = stats.peak,
                peakDbfs = stats.peakDbfs,
                rmsDbfs = stats.rmsDbfs,
                rmsFinRatio = stats.rmsFinRatio,
                tailSilencePct = stats.tailSilencePct,
                rate = stats.rate,
                channels = stats.channels,
                words = words,
                durationRatio = ratio?.let { roundTo(it, 2) },
            )
        }

        val state = if (findingList.any { it.severity == "FAIL" }) "FAIL" else "OK"
        return PackageResult(findingList, beats, state)
    }

    private fun loadReplanVoices(path: Path): Map<String, String> {
        if (!Files.isRegularFile(path)) return emptyMap()
        val script = try {
            LegacyScriptReader().read(path)
        } catch (error: IllegalArgumentException) {
            return emptyMap()
        }
        return script.beats.associate { it.id to it.voice }
    }

    private fun loadExceptions(path: Path): List<LegacyAudioException> {
        if (!Files.isRegularFile(path)) return emptyList()
        return try {
            yaml.decodeFromString<List<LegacyAudioException>>(Files.readString(path))
        } catch (error: SerializationException) {
            emptyList()
        }
    }

    private fun acceptException(
        finding: AudioQaFinding,
        exceptions: List<LegacyAudioException>,
    ): LegacyAudioException? = exceptions.firstOrNull { exception ->
        !exception.pkg.isNullOrEmpty() &&
            finding.detail.startsWith(exception.pkg) &&
            exception.regla == finding.rule
    }

    private fun wordCount(text: String): Int =
        text.split(WHITESPACE).filter { token -> token.any { it.isLetterOrDigit() } }.size

    private fun sha256(path: Path): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(path))
        return digest.joinToString("") { "%02x".format(it) }
    }

    private fun format(value: Double, decimals: Int): String =
        String.format(Locale.ROOT, "%.${decimals}f", value)

    private fun formatPercent(ratio: Double): String =
        String.format(Locale.ROOT, "%.0f%%", ratio * 100)

    private fun formatPercentSigned(ratio: Double): String =
        String.format(Locale.ROOT, "%+.0f%%", ratio * 100)

    private fun roundTo(value: Double, decimals: Int): Double {
        val factor = 10.0.pow(decimals)
        return kotlin.math.round(value * factor) / factor
    }

    private fun JsonObject?.stringField(name: String): String =
        ((this?.get(name)) as? JsonPrimitive)?.contentOrNull.orEmpty()

    private fun JsonObject?.doubleField(name: String): Double? =
        ((this?.get(name)) as? JsonPrimitive)?.doubleOrNull

    private companion object {
        const val TOL_DUR = 0.05
        const val PCT_TRUNC_FAIL = 0.60
        const val PCT_TRUNC_AVISO = 0.78
        const val MIN_WORDS = 4
        const val DRIFT_WPM = 0.15
        const val FS_CORTE = 0.18
        const val CLIP_LEVEL = 0.98
        val WHITESPACE = Regex("\\s+")
    }
}

@Serializable
private data class LegacyAudioException(
    val pkg: String? = null,
    val beat: String? = null,
    val regla: String? = null,
    val nota: String? = null,
)
