package com.rotalex.videostudio.core.engine.usage

import com.charleskorn.kaml.Yaml
import com.charleskorn.kaml.YamlConfiguration
import com.rotalex.videostudio.core.domain.UsagePackage
import com.rotalex.videostudio.core.domain.UsageReport
import com.rotalex.videostudio.core.domain.UsageSummary
import java.nio.file.Files
import java.nio.file.Path
import kotlin.math.round
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull

/**
 * Usage tracker (legacy T45): measures the real operating stock of
 * the platform from its own artifacts — TTS syntheses per package,
 * web searches consumed, rendered frames and derived artifacts — in
 * usage units, never prices. Everything is derived from disk; a
 * malformed manifest or cache file degrades to a skipped package or
 * zero entries instead of aborting the measurement.
 */
class UsageTracker(
    private val yaml: Yaml = Yaml(
        configuration = YamlConfiguration(encodeDefaults = true, strictMode = false),
    ),
) {
    fun build(payloadRoot: Path): UsageReport {
        val fabrica = payloadRoot.resolve("fabrica-guiones")
        val packages = packageUsages(fabrica.resolve("salidas"))

        val radarDir = fabrica.resolve("radar")
        val queriesPerRadar = countQueries(radarDir.resolve("consultas.yml"))
        val snapshots = countFiles(radarDir) { it.endsWith("_resultados.json") }
        val verifierRuns = countFiles(fabrica.resolve("reportes")) {
            it.startsWith("verificacion-") && it.endsWith(".json")
        }

        val totalAudioBytes = packages.sumOf { it.audioBytes }
        val totalRenderBytes = packages.sumOf { it.renderBytes }
        val totalDerivatives = packages.sumOf {
            it.coversBytes + it.postersBytes + it.publishBytes
        }
        val totalSeconds = oneDecimal(packages.sumOf { it.audioSeconds })

        return UsageReport(
            summary = UsageSummary(
                packages = packages.size,
                ttsUniqueSyntheses = packages.sumOf { it.uniqueSyntheses },
                ttsSeconds = totalSeconds,
                ttsAudioMb = mb(totalAudioBytes),
                webQueriesPerRadar = queriesPerRadar,
                webSnapshots = snapshots,
                webRadarSearchesEstimated = queriesPerRadar * snapshots,
                webVerifierRuns = verifierRuns,
                renderMp4s = packages.count { it.renderBytes > 0 },
                renderFrames = packages.sumOf { it.renderFrames },
                renderMb = mb(totalRenderBytes),
                derivativesMb = mb(totalDerivatives),
                platformMb = mb(totalAudioBytes + totalRenderBytes + totalDerivatives),
            ),
            packages = packages,
        )
    }

    private fun packageUsages(salidas: Path): List<UsagePackage> {
        if (!Files.isDirectory(salidas)) return emptyList()
        val dirs = Files.list(salidas).use { stream ->
            stream
                .filter { Files.isDirectory(it) && Files.isRegularFile(it.resolve("manifest.json")) }
                .sorted()
                .toList()
        }
        return dirs.mapNotNull { dir -> usageOf(dir) }
    }

    private fun usageOf(pkgDir: Path): UsagePackage? {
        val manifest = runCatching {
            Json.parseToJsonElement(Files.readString(pkgDir.resolve("manifest.json"))) as? JsonObject
        }.getOrNull() ?: return null
        val perBeat = ((manifest["audio"] as? JsonObject)?.get("per_beat") as? JsonObject)
            ?: JsonObject(emptyMap())
        val cacheFile = pkgDir.resolve("audio").resolve("cache.json")
        val cacheEntries = if (Files.isRegularFile(cacheFile)) {
            runCatching {
                (Json.parseToJsonElement(Files.readString(cacheFile)) as? JsonObject)?.size ?: 0
            }.getOrDefault(0)
        } else {
            0
        }
        val (audioBytes, audioFiles) = dirBytes(pkgDir.resolve("audio"))
        val (coversBytes, covers) = dirBytes(pkgDir.resolve("covers"))
        val (postersBytes, posters) = dirBytes(pkgDir.resolve("posters"))
        val (publishBytes, publishFiles) = dirBytes(pkgDir.resolve("publish"))
        val renderFile = pkgDir.resolve("render.mp4")
        return UsagePackage(
            slug = pkgDir.fileName.toString(),
            beats = perBeat.size,
            uniqueSyntheses = cacheEntries,
            audioSeconds = oneDecimal(perBeat.values.sumOf { beat ->
                ((beat as? JsonObject)?.get("duracion_s") as? JsonPrimitive)
                    ?.doubleOrNull ?: 0.0
            }),
            audioBytes = audioBytes,
            audioFiles = audioFiles,
            renderFrames = perBeat.values.sumOf { beat ->
                ((beat as? JsonObject)?.get("frames") as? JsonPrimitive)
                    ?.intOrNull ?: 0
            },
            renderBytes = if (Files.isRegularFile(renderFile)) Files.size(renderFile) else 0,
            coversBytes = coversBytes,
            covers = covers,
            postersBytes = postersBytes,
            posters = posters,
            publishBytes = publishBytes,
            publishFiles = publishFiles,
        )
    }

    private fun countQueries(consultasFile: Path): Int {
        if (!Files.isRegularFile(consultasFile)) return 0
        val parsed = runCatching {
            yaml.decodeFromString<LegacyConsultas>(Files.readString(consultasFile))
        }.getOrNull() ?: return 0
        return parsed.byAccount.values.sumOf { it.size } + parsed.generales.size
    }

    @Serializable
    private data class LegacyConsultas(
        @SerialName("por_cuenta") val byAccount: Map<String, List<String>> = emptyMap(),
        val generales: List<String> = emptyList(),
    )

    private fun countFiles(dir: Path, nameMatches: (String) -> Boolean): Int {
        if (!Files.isDirectory(dir)) return 0
        return Files.list(dir).use { stream ->
            stream
                .filter { Files.isRegularFile(it) && nameMatches(it.fileName.toString()) }
                .count()
                .toInt()
        }
    }

    private fun dirBytes(dir: Path): Pair<Long, Int> {
        if (!Files.isDirectory(dir)) return 0L to 0
        var total = 0L
        var count = 0
        Files.walk(dir).use { stream ->
            stream
                .filter { Files.isRegularFile(it) }
                .forEach { file ->
                    total += Files.size(file)
                    count++
                }
        }
        return total to count
    }

    companion object {
        fun mb(bytes: Long): Double = oneDecimal(bytes / 1_048_576.0)

        private fun oneDecimal(value: Double): Double = round(value * 10) / 10
    }
}
