package com.rotalex.videostudio.core.engine.render

import com.rotalex.videostudio.core.domain.RenderGestorFinding
import com.rotalex.videostudio.core.domain.RenderGestorReport
import com.rotalex.videostudio.core.domain.RenderPackageState
import com.rotalex.videostudio.core.engine.manifest.ManifestIndex
import java.nio.file.Files
import java.nio.file.Path
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull

/**
 * Render state manager (legacy T29b): per current package, says
 * whether its `render.mp4` is exactly the render of this
 * audio/timeline — CURRENT only when the QA report passes, the
 * rendered frame count equals the manifest timeline frames and the
 * script sha is still current. The MP4 is never re-decided here,
 * only compared against what the renderer left on disk.
 *
 * Both report shapes are read: the legacy farmrender report
 * (`qa` items, `frames_rendered`) and this project's render report
 * (`items`, `frames`).
 */
class RenderGestorChecker {

    fun analyze(payloadRoot: Path, onlySlug: String? = null): RenderGestorReport {
        val salidas = payloadRoot.resolve("fabrica-guiones").resolve("salidas")
        val guiones = payloadRoot.resolve("fabrica-guiones").resolve("guiones")
        val packageDirs = if (Files.isDirectory(salidas)) {
            Files.list(salidas).use { stream ->
                stream
                    .filter { Files.isDirectory(it) && Files.isRegularFile(it.resolve("manifest.json")) }
                    .filter { onlySlug == null || it.fileName.toString() == onlySlug }
                    .sorted()
                    .toList()
            }
        } else {
            emptyList()
        }

        val states = mutableListOf<RenderPackageState>()
        val findings = mutableListOf<RenderGestorFinding>()
        for (pkgDir in packageDirs) {
            val parsed = parseManifest(pkgDir.resolve("manifest.json")) ?: continue
            val scriptFile = guiones.resolve(parsed.scriptFile)
            val current = parsed.scriptFile.isNotEmpty() &&
                Files.isRegularFile(scriptFile) &&
                ManifestIndex.sha256Hex(scriptFile) == parsed.scriptSha
            val (state, detail) = stateOf(pkgDir, current, parsed.timelineFrames)
            val slug = pkgDir.fileName.toString()
            states += RenderPackageState(
                slug = slug,
                state = state,
                detail = detail,
                scriptCurrent = current,
            )
            when (state) {
                "BROKEN" -> findings += RenderGestorFinding(
                    "FAIL", "G1-render-roto", "$slug: $detail",
                )
                "STALE" -> findings += RenderGestorFinding(
                    "AVISO", "G2-render-stale", "$slug: $detail",
                )
                "NO_RENDER" -> findings += RenderGestorFinding(
                    "AVISO", "G3-sin-render", "$slug: $detail",
                )
            }
        }

        return RenderGestorReport(
            packages = states.size,
            current = states.count { it.state == "CURRENT" },
            states = states,
            findings = findings,
        )
    }

    private data class ParsedManifest(
        val scriptFile: String,
        val scriptSha: String,
        val timelineFrames: Int,
    )

    private fun parseManifest(file: Path): ParsedManifest? {
        val root = runCatching {
            Json.parseToJsonElement(Files.readString(file)) as? JsonObject
        }.getOrNull() ?: return null
        val guion = root["guion"] as? JsonObject
        val scriptFile = ((guion?.get("file")) as? JsonPrimitive)?.contentOrNull ?: ""
        val scriptSha = ((guion?.get("sha256")) as? JsonPrimitive)?.contentOrNull ?: ""
        val timelineFrames = ((root["timeline"] as? JsonObject)
            ?.get("frames") as? JsonPrimitive)?.intOrNull
            ?: ((root["audio"] as? JsonObject)?.get("per_beat") as? JsonObject)
                ?.values?.sumOf { beat ->
                    (((beat as? JsonObject)?.get("frames")) as? JsonPrimitive)
                        ?.intOrNull ?: 0
                }
            ?: 0
        return ParsedManifest(scriptFile, scriptSha, timelineFrames)
    }

    private fun stateOf(pkgDir: Path, scriptCurrent: Boolean, timelineFrames: Int): Pair<String, String> {
        val slug = pkgDir.fileName.toString()
        val mp4 = pkgDir.resolve("render.mp4")
        val reportFile = pkgDir.resolve("render_report.json")
        val hasMp4 = Files.isRegularFile(mp4)
        val hasReport = Files.isRegularFile(reportFile)

        if (!hasMp4 && !hasReport) {
            return "NO_RENDER" to "run the render pipeline for salidas/$slug"
        }
        if (!hasReport) {
            return "BROKEN" to "render.mp4 without render_report.json — re-render"
        }
        val report = runCatching {
            Json.parseToJsonElement(Files.readString(reportFile)) as? JsonObject
        }.getOrNull() ?: return "BROKEN" to "render_report.json unreadable"

        val qaItems = (report["qa"] ?: report["items"]) as? JsonArray ?: JsonArray(emptyList())
        val failedQa = qaItems.mapNotNull { element ->
            val item = element as? JsonObject ?: return@mapNotNull null
            val ok = ((item["ok"]) as? JsonPrimitive)?.contentOrNull == "true"
            if (ok) null else ((item["name"]) as? JsonPrimitive)?.contentOrNull ?: "?"
        }
        if (failedQa.isNotEmpty()) {
            return "BROKEN" to "render QA failed: ${failedQa.take(3).joinToString(", ")}"
        }
        if (!hasMp4) {
            return "BROKEN" to "report with OK QA but render.mp4 missing"
        }
        val renderedFrames = ((report["frames_rendered"] ?: report["frames"]) as? JsonPrimitive)
            ?.doubleOrNull?.toInt() ?: 0
        if (renderedFrames != timelineFrames) {
            return "STALE" to "render $renderedFrames frames vs timeline $timelineFrames " +
                "— re-render (pkg $slug)"
        }
        if (!scriptCurrent) {
            return "STALE" to "render of a package with outdated script (different sha)"
        }
        val fps = ((report["fps"]) as? JsonPrimitive)?.doubleOrNull
        val fpsText = if (fps == null) "?" else formatNumber(fps)
        return "CURRENT" to "$renderedFrames frames @ ${fpsText}fps"
    }

    private fun formatNumber(value: Double): String =
        if (value == value.toInt().toDouble()) value.toInt().toString() else value.toString()
}
