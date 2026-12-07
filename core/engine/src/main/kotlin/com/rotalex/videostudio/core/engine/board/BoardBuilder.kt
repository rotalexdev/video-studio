package com.rotalex.videostudio.core.engine.board

import com.charleskorn.kaml.Yaml
import com.charleskorn.kaml.YamlConfiguration
import com.rotalex.videostudio.core.domain.BoardFinding
import com.rotalex.videostudio.core.domain.BoardReport
import com.rotalex.videostudio.core.domain.MatrixData
import com.rotalex.videostudio.core.domain.RadarData
import com.rotalex.videostudio.core.domain.SeriesBoardEntry
import com.rotalex.videostudio.core.domain.VaultData
import com.rotalex.videostudio.core.engine.script.BibleLintService
import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull

/**
 * Builds the 9-block board from a payload directory, mirroring the legacy
 * `tablero.py` (T22): matrix, series, datos, bóveda, radar, protección,
 * producción, publicación, and the T26–T45 layer.
 *
 * Everything is derived from disk; a report that never ran leaves its
 * block absent (or counted 0 in protection/newLayer), never invented.
 * Open FAILs become findings once, with the legacy
 * `T-abierto-<tool>` / `T-nuevo-<tool>` rules.
 */
class BoardBuilder(
    private val yaml: Yaml = Yaml(
        configuration = YamlConfiguration(encodeDefaults = true, strictMode = false),
    ),
) {
    fun build(payload: Path): BoardReport {
        val findings = mutableListOf<BoardFinding>()
        val openFailures = linkedMapOf<String, Int>()

        val reportesDir = payload.resolve("reportes")
        val guionesDir = payload.resolve("guiones")
        val salidasDir = payload.resolve("salidas")

        val guionFiles = listFiles(guionesDir) { it.startsWith("guion") && it.endsWith(".yaml") }
        val slugBySha = linkedMapOf<String, String>()
        val shaBySlug = linkedMapOf<String, String>()
        for (file in guionFiles) {
            val slug = BibleLintService.slugOf(file.fileName.toString())
            val sha = sha256(file)
            if (slug !in shaBySlug) shaBySlug[slug] = sha
            if (sha !in slugBySha) slugBySha[sha] = file.fileName.toString()
        }

        val packageBySha = linkedMapOf<String, String>()
        if (Files.isDirectory(salidasDir)) {
            val packageDirs = Files.list(salidasDir).use { stream ->
                stream.filter { Files.isDirectory(it) }.sorted().toList()
            }
            for (packageDir in packageDirs) {
                val manifestPath = packageDir.resolve("manifest.json")
                if (!Files.isRegularFile(manifestPath)) continue
                val root = loadJson(manifestPath) as? JsonObject ?: continue
                val sha = (root["guion"] as? JsonObject).stringField("sha256")
                if (sha.isNotEmpty() && sha !in packageBySha) {
                    packageBySha[sha] = packageDir.fileName.toString()
                }
            }
        }

        val current = mutableListOf<String>()
        val withoutPackage = mutableListOf<String>()
        for (file in guionFiles) {
            val slug = BibleLintService.slugOf(file.fileName.toString())
            if (packageBySha[shaBySlug[slug]] != null) {
                current += slug
            } else {
                withoutPackage += slug
            }
        }
        val matrix = MatrixData(
            accounts = cuentasCount(payload),
            scripts = guionFiles.size,
            current = current,
            withoutPackage = withoutPackage,
        )

        val series = mutableListOf<SeriesBoardEntry>()
        for (seriesPath in listFiles(payload.resolve("series")) { it.endsWith(".yml") }) {
            val seriesFile = try {
                yaml.decodeFromString(LegacySeriesBoardFile.serializer(), Files.readString(seriesPath))
            } catch (error: SerializationException) {
                findings += BoardFinding(
                    severity = "FAIL",
                    rule = "T-series-parse",
                    detail = "series/${seriesPath.fileName}: ${error.message}",
                )
                continue
            }
            val episodes = seriesFile.episodios.orEmpty().map { episode ->
                val slug = episode.guionSlug.orEmpty()
                when {
                    episode.publicado == true -> "publ"
                    slug.isNotEmpty() -> if (packageBySha[shaBySlug[slug]] != null) "paq" else "guion"
                    else -> "brief"
                }
            }
            series += SeriesBoardEntry(
                account = seriesFile.cuenta?.ifEmpty { "-" } ?: "-",
                name = seriesFile.nombre,
                episodes = episodes,
            )
        }

        val verificaciones = listFiles(reportesDir) { it.startsWith("verificacion-") && it.endsWith(".json") }
        val datos: Map<String, Int>? = if (verificaciones.isEmpty()) {
            null
        } else {
            val counts = linkedMapOf<String, Int>()
            for (file in verificaciones) {
                val root = loadJson(file) as? JsonObject ?: continue
                for (claim in root.arrayField("claims")) {
                    val obj = claim as? JsonObject ?: continue
                    val estado = obj.stringField("estado").ifEmpty { "?" }
                    counts[estado] = (counts[estado] ?: 0) + 1
                }
            }
            counts
        }

        val vault = (loadJson(reportesDir.resolve("boveda.json")) as? JsonObject)?.let { root ->
            VaultData(
                pieces = root.intField("piezas") ?: 0,
                reused = root.intField("reutilizadas") ?: 0,
            )
        }

        val radarSnapshots = listFiles(payload.resolve("radar")) { it.endsWith("_resultados.json") }
        val radar = radarSnapshots.lastOrNull()?.let { snapshot ->
            val root = loadJson(snapshot) as? JsonObject
            RadarData(
                snapshot = snapshot.fileName.toString(),
                ideas = root?.arrayField("ideas")?.size ?: 0,
            )
        }

        val protection = linkedMapOf<String, Int>()
        for (name in PROTECTION_TOOLS) {
            val scan = failsDe(reportesDir, name)
            protection[name] = scan.fails.size
            if (scan.fails.isNotEmpty()) {
                findings += scan.fails.map { fail ->
                    BoardFinding(
                        severity = "FAIL",
                        rule = "T-abierto-$name",
                        detail = findingDetail(fail),
                    )
                }
                openFailures[name] = scan.fails.size
            }
        }

        val brollRoot = loadJson(reportesDir.resolve("broll.json")) as? JsonObject
        val brollWithoutCue = brollRoot?.get("pendientes")
        val vozScan = failsDe(reportesDir, "voz_huella")
        if (vozScan.avisos >= 0 && vozScan.fails.isNotEmpty()) {
            findings += vozScan.fails.map { fail ->
                BoardFinding(
                    severity = "FAIL",
                    rule = "T-abierto-voz_huella",
                    detail = findingDetail(fail),
                )
            }
            openFailures["voz_huella"] = vozScan.fails.size
        }

        val metricasPath = payload.resolve("metricas").resolve("metricas.csv")
        val metricsRows = if (Files.isRegularFile(metricasPath)) {
            val rows = Files.readAllLines(metricasPath).count { line ->
                line.isNotBlank() && !line.startsWith("#")
            }
            maxOf(rows - 1, 0)
        } else {
            0
        }

        val newLayer = linkedMapOf<String, Int>()
        for (name in NEW_LAYER_TOOLS) {
            val scan = failsDe(reportesDir, name)
            newLayer[name] = scan.fails.size
            if (scan.fails.isNotEmpty()) {
                findings += scan.fails.map { fail ->
                    BoardFinding(
                        severity = "FAIL",
                        rule = "T-nuevo-$name",
                        detail = findingDetail(fail),
                    )
                }
                openFailures[name] = scan.fails.size
            }
        }

        return BoardReport(
            matrix = matrix,
            series = series,
            data = datos,
            vault = vault,
            radar = radar,
            protection = protection,
            brollWithoutCue = brollWithoutCue,
            metricsRows = metricsRows,
            newLayer = newLayer,
            openFailures = openFailures.ifEmpty { null },
            findings = findings,
        )
    }

    private data class FailScan(
        val fails: List<JsonElement>,
        val avisos: Int,
    )

    private fun failsDe(reportesDir: Path, name: String): FailScan {
        val path = reportesDir.resolve("$name.json")
        if (!Files.isRegularFile(path)) return FailScan(emptyList(), -1)
        val root = loadJson(path) ?: return FailScan(emptyList(), -1)
        return when (name) {
            "anticolision" -> {
                val obj = root as? JsonObject ?: return FailScan(emptyList(), -1)
                FailScan(fails = obj.arrayField("choques"), avisos = obj.arrayField("avisos").size)
            }
            "biblia_estilo" -> {
                val items = (root as? JsonArray)?.toList().orEmpty()
                val fails = items.flatMap { item ->
                    ((item as? JsonObject)?.get("fallos") as? JsonArray)?.toList().orEmpty()
                }
                FailScan(fails = fails, avisos = 0)
            }
            "filtro_palabras" -> {
                val hallazgos = (root as? JsonObject)?.arrayField("hallazgos").orEmpty()
                val fails = hallazgos.filter { element ->
                    val severity = (element as? JsonObject).stringField("severidad")
                    severity == "bloqueante" || severity == "blocking"
                }
                FailScan(fails = fails, avisos = hallazgos.size - fails.size)
            }
            else -> {
                val hallazgos = if (root is JsonArray) {
                    root.toList()
                } else {
                    (root as? JsonObject)?.arrayField("hallazgos").orEmpty()
                }
                val fails = hallazgos.filter { element ->
                    (element as? JsonObject).stringField("sev") == "FAIL"
                }
                FailScan(fails = fails, avisos = hallazgos.size - fails.size)
            }
        }
    }

    private fun findingDetail(fail: JsonElement): String {
        val obj = fail as? JsonObject
        val text = obj.stringField("regla").ifEmpty {
            obj.stringField("detalle").ifEmpty { fail.toString() }
        }
        return text.take(160)
    }

    private fun cuentasCount(payload: Path): Int {
        val cuentasPath = payload.resolve("cuentas.yml")
        if (!Files.isRegularFile(cuentasPath)) return 0
        return try {
            yaml.decodeFromString(LegacyCuentasCountFile.serializer(), Files.readString(cuentasPath))
                .cuentas.size
        } catch (error: SerializationException) {
            0
        }
    }

    private fun loadJson(path: Path): JsonElement? {
        if (!Files.isRegularFile(path)) return null
        return try {
            Json.parseToJsonElement(Files.readString(path))
        } catch (error: SerializationException) {
            null
        }
    }

    private fun listFiles(dir: Path, nameMatches: (String) -> Boolean): List<Path> {
        if (!Files.isDirectory(dir)) return emptyList()
        return Files.list(dir).use { stream ->
            stream
                .filter { Files.isRegularFile(it) }
                .filter { nameMatches(it.fileName.toString()) }
                .sorted()
                .toList()
        }
    }

    private fun sha256(path: Path): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(path))
        return digest.joinToString("") { "%02x".format(it) }
    }

    private fun JsonObject?.stringField(name: String): String =
        ((this?.get(name)) as? JsonPrimitive)?.contentOrNull.orEmpty()

    private fun JsonObject?.intField(name: String): Int? =
        ((this?.get(name)) as? JsonPrimitive)?.intOrNull

    private fun JsonObject?.arrayField(name: String): List<JsonElement> =
        ((this?.get(name)) as? JsonArray)?.toList().orEmpty()

    private companion object {
        val PROTECTION_TOOLS = listOf("anticolision", "biblia_estilo", "filtro_palabras", "boveda")
        val NEW_LAYER_TOOLS = listOf(
            "qa_audio",
            "ab_hooks",
            "retencion",
            "enrutador",
            "doctor",
            "covers",
            "srt_beats",
            "render_gestor",
            "pacing",
            "snapshot",
            "optimizador",
            "dub_planner",
            "mediakit",
            "fatiga_formato",
            "campanas",
            "manual_op",
            "uso",
            "fuentes_vivas",
            "handles",
            "adaptador",
        )
    }
}

@Serializable
private data class LegacyCuentasCountFile(
    val cuentas: List<LegacyCuentaIdFile> = emptyList(),
)

@Serializable
private data class LegacyCuentaIdFile(
    val id: String = "",
)

@Serializable
private data class LegacySeriesBoardFile(
    val cuenta: String? = null,
    val nombre: String? = null,
    val episodios: List<LegacyBoardEpisode>? = null,
)

@Serializable
private data class LegacyBoardEpisode(
    @SerialName("guion_slug") val guionSlug: String? = null,
    val publicado: Boolean? = null,
)
