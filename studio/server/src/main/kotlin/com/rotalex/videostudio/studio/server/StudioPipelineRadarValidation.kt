package com.rotalex.videostudio.studio.server

import com.rotalex.videostudio.core.domain.PipelineRunReport
import com.rotalex.videostudio.core.domain.RadarMetricRow
import com.rotalex.videostudio.core.domain.RadarTopicsReport
import com.rotalex.videostudio.core.domain.ports.AccountStore
import com.rotalex.videostudio.core.engine.radar.MetricsRadar
import com.rotalex.videostudio.core.engine.router.ScriptDestination
import com.rotalex.videostudio.core.engine.script.BibleLintService
import com.rotalex.videostudio.core.engine.script.LegacyScriptReader
import com.rotalex.videostudio.core.engine.series.SeriesPlanner
import io.ktor.http.HttpStatusCode
import kotlinx.serialization.SerializationException
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path

/**
 * Shared reading and validation helpers for the pipeline/radar
 * read API (idea 48): stage selection, capped report reads and
 * read-only workspace scans, all answering as
 * [ScriptApiException] so handlers map them to one error body.
 */

private val STAGE_SELECTIONS: Map<String, List<String>> =
    mapOf(
        "pipeline" to listOf("pre-render", "daily"),
        "pre-render" to listOf("pre-render"),
        "daily" to listOf("daily"),
        "weekly" to listOf("weekly"),
        "all" to listOf("all"),
    )

private val RADAR_SNAPSHOT_FILE = Regex("""\d{4}-\d{2}-\d{2}_resultados\.json""")

internal fun pipelineStagesFor(stage: String): List<String> =
    STAGE_SELECTIONS[stage]
        ?: throw ScriptApiException(
            HttpStatusCode.BadRequest,
            "stage is not a valid pipeline stage: $stage",
        )

internal fun readAccountCount(accountStore: AccountStore): Int =
    try {
        accountStore.list().size
    } catch (error: IOException) {
        throw ScriptApiException(HttpStatusCode.InternalServerError, "could not read accounts", error)
    } catch (error: SerializationException) {
        throw ScriptApiException(HttpStatusCode.InternalServerError, "could not read accounts", error)
    }

internal fun readPipelineReport(
    file: Path,
    json: Json,
): PipelineRunReport {
    val text = readPipelineReportText(file)
    return try {
        json.decodeFromString<PipelineRunReport>(text)
    } catch (error: SerializationException) {
        throw ScriptApiException(HttpStatusCode.InternalServerError, "pipeline report is corrupt", error)
    }
}

private fun readPipelineReportText(file: Path): String =
    try {
        if (Files.size(file) > MAX_PIPELINE_REPORT_BYTES) {
            throw ScriptApiException(HttpStatusCode.InternalServerError, "pipeline report is too large")
        }
        Files.readString(file)
    } catch (error: IOException) {
        throw ScriptApiException(HttpStatusCode.InternalServerError, "pipeline report is unreadable", error)
    }

internal fun thresholdQuery(
    raw: String?,
    name: String,
    default: Double,
): Double {
    if (raw == null) return default
    val value = raw.toDoubleOrNull()
    if (value == null || !value.isFinite() || value !in 0.0..1.0) {
        throw ScriptApiException(HttpStatusCode.BadRequest, "$name must be a number between 0 and 1")
    }
    return value
}

@Suppress("UnreachableCode") // detekt false positive after Files.list try-assign
internal fun scriptDestinations(workspaceRoot: Path): List<ScriptDestination> {
    val guionesDir = workspaceRoot.resolve("fabrica-guiones").resolve("guiones")
    if (!Files.isDirectory(guionesDir)) return emptyList()
    val reader = LegacyScriptReader()
    val files =
        try {
            Files.list(guionesDir).use { stream ->
                stream
                    .filter { Files.isRegularFile(it) }
                    .filter { it.fileName.toString().startsWith("guion") && it.fileName.toString().endsWith(".yaml") }
                    .sorted()
                    .toList()
            }
        } catch (error: IOException) {
            throw ScriptApiException(HttpStatusCode.InternalServerError, "could not read scripts", error)
        }
    return files.mapNotNull { file ->
        val script = runCatching { reader.read(file) }.getOrNull() ?: return@mapNotNull null
        val firstBeat = script.beats.firstOrNull()
        val hook = firstBeat?.voice.orEmpty()
        ScriptDestination(
            slug = BibleLintService.slugOf(file.fileName.toString()),
            account = script.account,
            topic = script.topic,
            tokens = SeriesPlanner.contentTokens("${script.topic} $hook").toSet(),
        )
    }
}

internal fun readMetricRows(csvFile: Path): List<RadarMetricRow> {
    val text =
        try {
            Files.readString(csvFile)
        } catch (error: IOException) {
            throw ScriptApiException(HttpStatusCode.InternalServerError, "could not read metrics data", error)
        }
    return try {
        MetricsRadar().parseRows(text)
    } catch (error: IllegalArgumentException) {
        throw ScriptApiException(HttpStatusCode.InternalServerError, "could not read metrics data", error)
    }
}

@Suppress("UnreachableCode") // detekt false positive after Files.list try-assign
internal fun latestRadarSnapshot(workspaceRoot: Path): Path? {
    val radarDir = workspaceRoot.resolve("fabrica-guiones").resolve("radar")
    if (!Files.isDirectory(radarDir)) return null
    val snapshots =
        try {
            Files.list(radarDir).use { stream ->
                stream
                    .filter { Files.isRegularFile(it) && RADAR_SNAPSHOT_FILE.matches(it.fileName.toString()) }
                    .sorted()
                    .toList()
            }
        } catch (error: IOException) {
            throw ScriptApiException(HttpStatusCode.InternalServerError, "could not list radar snapshots", error)
        }
    return snapshots.lastOrNull()
}

internal fun readRadarTopicsReport(
    file: Path,
    json: Json,
): RadarTopicsReport {
    val text =
        try {
            Files.readString(file)
        } catch (error: IOException) {
            throw ScriptApiException(HttpStatusCode.InternalServerError, "radar snapshot is unreadable", error)
        }
    return try {
        json.decodeFromString<RadarTopicsReport>(text)
    } catch (error: SerializationException) {
        throw ScriptApiException(HttpStatusCode.InternalServerError, "radar snapshot is unreadable", error)
    }
}

internal fun expandedStages(stages: List<String>): List<String> {
    val expanded = stages.flatMap { pipelineStagesFor(it) }
    if (expanded.isEmpty()) {
        throw ScriptApiException(HttpStatusCode.BadRequest, "stages must not be empty")
    }
    return expanded
}
