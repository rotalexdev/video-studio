package com.rotalex.videostudio.core.engine.status

import com.rotalex.videostudio.core.domain.TandaEntry
import com.rotalex.videostudio.core.domain.TandaStatusReport
import com.rotalex.videostudio.core.engine.script.BibleLintService
import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest
import java.util.Locale
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull

/**
 * Classifies every script of a payload against its package manifest,
 * mirroring the legacy `tanda_status.py`: direct slug match first, then
 * SHA-256 match under any (historical) package folder; mismatched or
 * missing packages are pending, and manifests matching no current
 * script are orphan warnings.
 */
class TandaStatusChecker {
    fun check(payload: Path): TandaStatusReport {
        val guionesDir = payload.resolve("guiones")
        val salidasDir = payload.resolve("salidas")

        val manifests = linkedMapOf<String, ManifestInfo>()
        if (Files.isDirectory(salidasDir)) {
            val packageDirs = Files.list(salidasDir).use { stream ->
                stream.filter { Files.isDirectory(it) }.sorted().toList()
            }
            for (packageDir in packageDirs) {
                val manifestPath = packageDir.resolve("manifest.json")
                if (!Files.isRegularFile(manifestPath)) continue
                manifests[packageDir.fileName.toString()] = loadManifest(manifestPath)
            }
        }

        val guionFiles = if (Files.isDirectory(guionesDir)) {
            Files.list(guionesDir).use { stream ->
                stream
                    .filter { Files.isRegularFile(it) }
                    .filter {
                        val name = it.fileName.toString()
                        name.startsWith("guion") && name.endsWith(".yaml")
                    }
                    .sorted()
                    .toList()
            }
        } else {
            emptyList()
        }

        val upToDate = mutableListOf<TandaEntry>()
        val pending = mutableListOf<TandaEntry>()
        val scriptShas = mutableSetOf<String>()
        for (file in guionFiles) {
            val fileName = file.fileName.toString()
            val slug = BibleLintService.slugOf(fileName)
            val scriptSha = sha256(file)
            scriptShas += scriptSha
            val manifest = manifests[slug]
            when {
                manifest == null -> {
                    val bySha = manifests.entries.firstOrNull { (_, info) ->
                        !info.error && info.sha == scriptSha
                    }
                    if (bySha != null) {
                        upToDate += TandaEntry(
                            file = fileName,
                            slug = bySha.key,
                            detail = "sha match (historical slug)",
                        )
                    } else {
                        pending += TandaEntry(file = fileName, slug = slug, detail = "no package")
                    }
                }
                manifest.sha == scriptSha -> {
                    val detail = if (manifest.duration != null) {
                        "sha match, dur=${format(manifest.duration, 1)}s " +
                            "frames=${manifest.frames ?: "?"} @${format(manifest.fps ?: 0.0, 0)}fps"
                    } else {
                        "sha match"
                    }
                    upToDate += TandaEntry(file = fileName, slug = slug, detail = detail)
                }
                else -> {
                    pending += TandaEntry(
                        file = fileName,
                        slug = slug,
                        detail = "stale sha script=${scriptSha.take(8)} manifest=${manifest.sha.take(8)}",
                    )
                }
            }
        }

        val warnings = mutableListOf<String>()
        for ((slug, info) in manifests) {
            if (!info.error && info.sha.isNotEmpty() && info.sha !in scriptShas) {
                warnings += "salidas/$slug/ does not correspond to any current script " +
                    "(sha ${info.sha.take(8)})"
            }
        }

        return TandaStatusReport(
            upToDate = upToDate,
            pending = pending,
            warnings = warnings,
        )
    }

    private data class ManifestInfo(
        val sha: String,
        val error: Boolean,
        val duration: Double? = null,
        val frames: Int? = null,
        val fps: Double? = null,
    )

    private fun loadManifest(path: Path): ManifestInfo {
        val root = try {
            Json.parseToJsonElement(Files.readString(path)) as? JsonObject
        } catch (error: SerializationException) {
            null
        } ?: return ManifestInfo(sha = "", error = true)
        val guion = root["guion"] as? JsonObject
        val timeline = root["timeline"] as? JsonObject
        return ManifestInfo(
            sha = guion.stringField("sha256"),
            error = false,
            duration = timeline.doubleField("duracion_s"),
            frames = timeline.intField("frames"),
            fps = timeline.doubleField("fps"),
        )
    }

    private fun sha256(path: Path): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(path))
        return digest.joinToString("") { "%02x".format(it) }
    }

    private fun format(value: Double, decimals: Int): String =
        String.format(Locale.ROOT, "%.${decimals}f", value)

    private fun JsonObject?.stringField(name: String): String =
        ((this?.get(name)) as? JsonPrimitive)?.contentOrNull.orEmpty()

    private fun JsonObject?.doubleField(name: String): Double? =
        ((this?.get(name)) as? JsonPrimitive)?.doubleOrNull

    private fun JsonObject?.intField(name: String): Int? =
        ((this?.get(name)) as? JsonPrimitive)?.intOrNull
}
