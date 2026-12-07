package com.rotalex.videostudio.core.engine.doctor

import com.charleskorn.kaml.Yaml
import com.charleskorn.kaml.YamlConfiguration
import com.charleskorn.kaml.YamlList
import com.rotalex.videostudio.core.domain.DoctorFinding
import com.rotalex.videostudio.core.domain.ReferenceDoctorReport
import com.rotalex.videostudio.core.engine.script.BibleLintService
import java.nio.file.Files
import java.nio.file.Path
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject

/**
 * Validates every cross-reference of a legacy `fabrica-guiones` payload,
 * mirroring the legacy `doctor.py` (T34) D1–D8 checks: series against
 * scripts and cuentas, the vault manual, bio completeness and files,
 * dub origins, metric slugs, calendar plan entries, and package
 * manifests against `guiones/`.
 *
 * Optional inputs (vault manual, metricas, calendario, dubs, salidas)
 * are skipped when absent, exactly as in the legacy. Rule ids are the
 * legacy machine ids; details are English. The payload is only read.
 */
class ReferenceDoctor(
    private val yaml: Yaml = Yaml(
        configuration = YamlConfiguration(encodeDefaults = true, strictMode = false),
    ),
) {
    fun check(payload: Path): ReferenceDoctorReport {
        val cuentasPath = payload.resolve("cuentas.yml")
        require(Files.isRegularFile(cuentasPath)) { "Missing cuentas.yml in $payload" }
        val cuentasFile = yaml.decodeFromString(LegacyCuentasFile.serializer(), Files.readString(cuentasPath))
        val accountIds = cuentasFile.cuentas.map { it.id }
        val accountIdSet = accountIds.toSet()

        val findings = mutableListOf<DoctorFinding>()
        fun fail(rule: String, detail: String) {
            findings += DoctorFinding(rule = rule, detail = detail)
        }

        val guionesDir = payload.resolve("guiones")
        val guionFiles = listFiles(guionesDir) { it.startsWith("guion") && it.endsWith(".yaml") }
        val slugs = guionFiles.map { BibleLintService.slugOf(it.fileName.toString()) }.toSet()

        val salidasDir = payload.resolve("salidas")
        val carpetas = if (Files.isDirectory(salidasDir)) {
            Files.list(salidasDir).use { stream ->
                stream.filter { Files.isDirectory(it) }.map { it.fileName.toString() }.toList().toSet()
            }
        } else {
            emptySet()
        }

        for (seriesPath in listFiles(payload.resolve("series")) { it.endsWith(".yml") }) {
            val series = try {
                yaml.decodeFromString(LegacySeriesFile.serializer(), Files.readString(seriesPath))
            } catch (error: SerializationException) {
                fail("D2-serie-parse", "series/${seriesPath.fileName}: ${error.message}")
                continue
            }
            if (series.cuenta !in accountIdSet) {
                fail(
                    "D2-serie-cuenta",
                    "series/${seriesPath.fileName}: account ${series.cuenta} is not in cuentas.yml",
                )
            }
            for (episode in series.episodios.orEmpty()) {
                val slug = episode.guionSlug.orEmpty()
                if (slug.isNotEmpty() && slug !in slugs) {
                    fail(
                        "D1-ep-slug",
                        "series/${seriesPath.fileName} EP${episode.n}: " +
                            "guion_slug \"$slug\" does not exist in guiones/",
                    )
                }
            }
        }

        val manualPath = payload.resolve("boveda").resolve("manual.yml")
        if (Files.isRegularFile(manualPath)) {
            val text = Files.readString(manualPath)
            val node = try {
                yaml.parseToYamlNode(text)
            } catch (error: SerializationException) {
                fail("D3-manual-parse", "boveda/manual.yml: ${error.message}")
                null
            }
            if (node != null && node !is YamlList) {
                fail("D3-manual-estructura", "boveda/manual.yml must be a LIST of pieces")
            } else if (node is YamlList) {
                val items = try {
                    yaml.decodeFromString<List<LegacyManualItem>>(text)
                } catch (error: SerializationException) {
                    fail("D3-manual-parse", "boveda/manual.yml: ${error.message}")
                    emptyList()
                }
                for (item in items) {
                    if (item.cuenta !in accountIdSet) {
                        fail("D3-manual-cuenta", "manual.yml: account \"${item.cuenta}\" is invalid")
                    }
                    if (item.tipo !in TIPOS_BOVEDA) {
                        fail(
                            "D3-manual-tipo",
                            "manual.yml: type \"${item.tipo}\" is not one of [claim, cta, frase, hook]",
                        )
                    }
                }
            }
        }

        for (accountId in accountIds.toSet()) {
            val bio = cuentasFile.bioPorCuenta[accountId]
            if (bio == null) {
                fail("D4-bio-falta", "cuentas.yml: no bio_por_cuenta for $accountId")
                continue
            }
            val fields = mapOf(
                "handle" to bio.handle,
                "bio" to bio.bio,
                "oferta" to bio.oferta,
            )
            for ((field, value) in fields) {
                if (value.isNullOrBlank()) {
                    fail("D4-bio-campo", "bio_por_cuenta.$accountId: field \"$field\" is empty")
                }
            }
            if (!Files.isRegularFile(payload.resolve("bio").resolve("$accountId.html"))) {
                fail("D4-bio-html", "bio/$accountId.html does not exist")
            }
        }

        for (dubPath in listFiles(payload.resolve("guiones-dub")) { it.startsWith("guion") && it.endsWith(".yaml") }) {
            val base = dubPath.fileName.toString().removePrefix("guion-")
            val originBase = base.substringBeforeLast("-dub", base)
            val origin = BibleLintService.slugOf("guion-$originBase.yaml")
            if (origin !in slugs) {
                fail(
                    "D5-dub-huerfano",
                    "guiones-dub/${dubPath.fileName}: origin \"$origin\" does not exist in guiones/",
                )
            }
        }

        val metricasPath = payload.resolve("metricas").resolve("metricas.csv")
        if (Files.isRegularFile(metricasPath)) {
            for (line in Files.readAllLines(metricasPath)) {
                if (line.isBlank() || line.startsWith("#")) continue
                val fields = line.split(",")
                if (fields.firstOrNull()?.trim() == "fecha") continue
                val slug = fields.getOrNull(1)?.trim().orEmpty()
                if (slug.isNotEmpty() && slug !in slugs && slug !in carpetas) {
                    fail(
                        "D6-metricas-slug",
                        "metricas.csv: slug \"$slug\" does not exist in guiones/ or salidas/",
                    )
                }
            }
        }

        val calendarioPath = payload.resolve("reportes").resolve("calendario.json")
        if (Files.isRegularFile(calendarioPath)) {
            val root = try {
                Json.parseToJsonElement(Files.readString(calendarioPath)).jsonObject
            } catch (error: SerializationException) {
                fail("D7-calendario-parse", "reportes/calendario.json: unreadable JSON")
                null
            }
            val plan = root?.get("plan")?.jsonArray.orEmpty()
            for (entry in plan) {
                val item = entry as? JsonObject ?: continue
                val fecha = item.stringField("fecha")
                val slug = item.stringField("slug")
                if (slug.isNotEmpty() && slug !in slugs) {
                    fail("D7-calendario-slug", "calendar $fecha: slug \"$slug\" does not exist in guiones/")
                }
                val carpeta = item.stringField("carpeta")
                if (carpeta.isNotEmpty() && carpeta !in carpetas) {
                    fail(
                        "D7-calendario-paquete",
                        "calendar $fecha: package \"$carpeta\" is not in salidas/",
                    )
                }
            }
        }

        if (Files.isDirectory(salidasDir)) {
            val packageDirs = Files.list(salidasDir).use { stream ->
                stream.filter { Files.isDirectory(it) }.sorted().toList()
            }
            for (packageDir in packageDirs) {
                val manifestPath = packageDir.resolve("manifest.json")
                if (!Files.isRegularFile(manifestPath)) continue
                val root = try {
                    Json.parseToJsonElement(Files.readString(manifestPath)).jsonObject
                } catch (error: SerializationException) {
                    fail("D8-manifest-parse", "salidas/${packageDir.fileName}: unreadable manifest")
                    continue
                }
                val guionFile = (root["guion"] as? JsonObject).stringField("file")
                if (guionFile.isNotEmpty() && !Files.exists(guionesDir.resolve(guionFile))) {
                    fail(
                        "D8-manifest-guion",
                        "salidas/${packageDir.fileName}: guion.file \"$guionFile\" " +
                            "does not exist in guiones/",
                    )
                }
            }
        }

        return ReferenceDoctorReport(
            findings = findings,
            scripts = guionFiles.size,
            accounts = accountIdSet.size,
        )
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

    private fun JsonObject?.stringField(name: String): String =
        ((this?.get(name)) as? JsonPrimitive)?.contentOrNull.orEmpty()

    private companion object {
        val TIPOS_BOVEDA = setOf("hook", "cta", "claim", "frase")
    }
}

@Serializable
private data class LegacyCuentasFile(
    val cuentas: List<LegacyCuentaFile> = emptyList(),
    @SerialName("bio_por_cuenta") val bioPorCuenta: Map<String, LegacyBioFile> = emptyMap(),
)

@Serializable
private data class LegacyCuentaFile(
    val id: String,
)

@Serializable
private data class LegacyBioFile(
    val handle: String? = null,
    val bio: String? = null,
    val oferta: String? = null,
)

@Serializable
private data class LegacySeriesFile(
    val cuenta: String? = null,
    val episodios: List<LegacyEpisodeFile>? = null,
)

@Serializable
private data class LegacyEpisodeFile(
    val n: Int? = null,
    @SerialName("guion_slug") val guionSlug: String? = null,
)

@Serializable
private data class LegacyManualItem(
    val cuenta: String? = null,
    val tipo: String? = null,
)
