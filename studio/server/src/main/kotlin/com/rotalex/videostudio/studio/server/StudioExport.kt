package com.rotalex.videostudio.studio.server

import com.rotalex.videostudio.core.domain.Publication
import com.rotalex.videostudio.core.domain.ports.AccountStore
import com.rotalex.videostudio.core.engine.audio.WavAnalyzer
import com.rotalex.videostudio.core.engine.render.PublishKitBuilder
import com.rotalex.videostudio.core.engine.script.BibleLintService
import com.rotalex.videostudio.core.engine.script.LegacyScriptReader
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.call
import io.ktor.server.response.header
import io.ktor.server.response.respondBytes
import io.ktor.server.response.respondText
import io.ktor.server.routing.Route
import io.ktor.server.routing.post
import java.io.ByteArrayOutputStream
import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * The `POST /api/export` body: a workspace script to publish,
 * its narration (optional, for duration), an optional slug
 * override, and the account whose publication block applies.
 */
@Serializable
data class ExportRequest(
    val script: String,
    val slug: String? = null,
    val narration: String? = null,
    val account: String? = null,
)

/**
 * Builds the publish package for one export request: the same
 * `PublishKitBuilder` flow as the `publish kit` CLI (legacy
 * script read, sha256 package lookup under `salidas/`, account
 * publication), packaged as a deterministic zip. Covers from a
 * matched rendered package are included when present.
 */
class PublishKitExporter(
    private val workspaceRoot: Path,
    private val accounts: AccountStore?,
) {
    /** Returns the slug and the zip bytes for [request]. */
    fun export(request: ExportRequest): Pair<String, ByteArray> {
        val scriptPath = RenderRequests.resolveInsideWorkspace(workspaceRoot, request.script, "script")
        val narrationPath = request.narration?.takeIf { it.isNotBlank() }?.let {
            RenderRequests.resolveInsideWorkspace(workspaceRoot, it, "narration")
        }
        val script = LegacyScriptReader().read(scriptPath)
        val slug = request.slug?.takeIf { it.isNotBlank() }
            ?: BibleLintService.slugOf(scriptPath.fileName.toString())
        val scriptSha = sha256Hex(Files.readAllBytes(scriptPath))
        val packageDir = PublishKitBuilder.findPackageBySha(workspaceRoot.resolve("salidas"), scriptSha)
            ?: Files.createTempDirectory("video-studio-export-")
        try {
            val publication = publicationFor(request.account ?: script.account)
            val durationS = narrationPath?.let { wav ->
                runCatching { WavAnalyzer().analyze(wav).durationS }.getOrNull()
            } ?: script.duration?.takeIf { it > 0 }
                ?: script.beats.lastOrNull()?.tOut
                ?: 0.0
            val result = PublishKitBuilder().build(
                script = script,
                slug = slug,
                scriptSha256 = scriptSha,
                packageDir = packageDir,
                durationS = durationS,
                publication = publication,
            )
            val kitJson = Json { prettyPrint = true; encodeDefaults = true }
                .encodeToString(result.kit)
            val entries = linkedMapOf(
                "caption-tiktok.txt" to (result.tiktok + "\n").toByteArray(),
                "caption-reels.txt" to (result.reels + "\n").toByteArray(),
                "caption-shorts.txt" to
                    ("${result.shortsTitle}\n\n${result.shortsDescription}\n").toByteArray(),
                "publish-kit.json" to (kitJson + "\n").toByteArray(),
            )
            packageDir.resolve("posters").takeIf { Files.isDirectory(it) }?.let { posters ->
                Files.list(posters).use { stream ->
                    stream
                        .filter { Files.isRegularFile(it) && it.fileName.toString().endsWith(".png") }
                        .sorted()
                        .forEach { entries["posters/${it.fileName}"] = Files.readAllBytes(it) }
                }
            }
            return slug to zip(entries)
        } finally {
            if (packageDir.resolve("manifest.json").let { !Files.isRegularFile(it) }) {
                deleteQuietly(packageDir)
            }
        }
    }

    private fun publicationFor(account: String?): Publication? = runCatching {
        accounts?.get(account ?: "")?.account?.publication
    }.getOrNull()

    private fun zip(entries: Map<String, ByteArray>): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            entries.toSortedMap().forEach { (name, bytes) ->
                val entry = ZipEntry(name)
                entry.time = 0L
                zip.putNextEntry(entry)
                zip.write(bytes)
                zip.closeEntry()
            }
        }
        return out.toByteArray()
    }

    private fun deleteQuietly(dir: Path) {
        runCatching {
            Files.walk(dir).use { stream ->
                stream.sorted(Comparator.reverseOrder()).forEach { Files.deleteIfExists(it) }
            }
        }
    }

    private fun sha256Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
}

/**
 * Export API (§14.5): `POST /api/export` answers the publish-kit
 * zip for a workspace script. Synchronous by design — the kit
 * builder is text-only; MP4 rendering stays in background jobs.
 */
fun Route.studioExportRoutes(
    workspaceRoot: Path,
    accounts: AccountStore?,
    authToken: String?,
    json: Json,
    exporter: PublishKitExporter = PublishKitExporter(workspaceRoot, accounts),
) {
    suspend fun io.ktor.server.application.ApplicationCall.respondError(
        status: HttpStatusCode,
        message: String,
    ) {
        respondText(
            json.encodeToString(ApiError(message)),
            ContentType.Application.Json,
            status,
        )
    }

    post("/api/export") {
        if (!call.checkStudioToken(authToken, json)) return@post
        val request = try {
            json.decodeFromString<ExportRequest>(call.receiveTextLimited(MAX_JSON_BODY_BYTES) ?: return@post)
        } catch (error: Exception) {
            call.respondError(HttpStatusCode.BadRequest, "invalid export request: ${error.message}")
            return@post
        }
        val (slug, zipBytes) = try {
            exporter.export(request)
        } catch (error: Exception) {
            call.respondError(HttpStatusCode.BadRequest, error.message ?: "export failed")
            return@post
        }
        call.response.header(
            HttpHeaders.ContentDisposition,
            "attachment; filename=\"$slug-publish-kit.zip\"",
        )
        call.respondBytes(zipBytes, ContentType.Application.Zip)
    }
}

/** OpenAPI descriptors for the export route. */
internal val exportRouteDescriptors =
    listOf(
        ApiRouteDescriptor(
            method = "POST",
            path = "/api/export",
            summary = "Build publish kit zip",
            request = ExportRequest.serializer(),
            responseKind = ApiResponseKind.BINARY,
            binaryMediaType = "application/zip",
            errors = mapOf(HttpStatusCode.BadRequest to "Bad Request"),
        ),
    )
