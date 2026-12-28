package com.rotalex.videostudio.studio.server

import com.rotalex.videostudio.core.accounts.FileAccountStore
import com.rotalex.videostudio.core.domain.StudioProject
import com.rotalex.videostudio.core.domain.StudioProjectDraft
import com.rotalex.videostudio.core.domain.ports.AccountStore
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.Application
import io.ktor.server.application.ApplicationCall
import io.ktor.server.application.call
import io.ktor.server.application.install
import io.ktor.server.cio.CIO
import io.ktor.server.engine.embeddedServer
import io.ktor.server.plugins.defaultheaders.DefaultHeaders
import io.ktor.server.request.receiveChannel
import io.ktor.utils.io.readAvailable
import io.ktor.server.response.respond
import io.ktor.server.response.respondFile
import io.ktor.server.response.respondText
import io.ktor.server.response.header
import io.ktor.server.response.respondTextWriter
import io.ktor.server.routing.delete
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.put
import io.ktor.server.routing.routing
import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.flow.collect
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json

const val STUDIO_TOKEN_HEADER = "X-Studio-Token"

/**
 * Generates a per-session studio token: 32 random bytes from
 * [SecureRandom], hex-encoded (64 chars). Printed once by `serve`
 * when generated (§14.6).
 */
fun generateStudioToken(): String {
    val bytes = ByteArray(32)
    SecureRandom().nextBytes(bytes)
    return bytes.joinToString("") { "%02x".format(it) }
}

private fun tokenMatches(expected: String, provided: String?): Boolean =
    provided != null && MessageDigest.isEqual(
        expected.toByteArray(Charsets.UTF_8),
        provided.toByteArray(Charsets.UTF_8),
    )

/**
 * Constant-time studio token guard shared by every protected route
 * group, including the accounts API.
 */
internal suspend fun ApplicationCall.checkStudioToken(authToken: String?, json: Json): Boolean {
    if (authToken != null && !tokenMatches(authToken, request.headers[STUDIO_TOKEN_HEADER])) {
        respondText(
            json.encodeToString(ApiError("unauthorized")),
            ContentType.Application.Json,
            HttpStatusCode.Unauthorized,
        )
        return false
    }
    return true
}

@Serializable
internal data class ApiError(val error: String)

/** Maximum request body for the small JSON APIs (1 MiB). */
const val MAX_JSON_BODY_BYTES: Int = 1024 * 1024

/** Maximum request body for audio JSON APIs incl. base64 audio (16 MiB). */
const val MAX_AUDIO_BODY_BYTES: Int = 16 * 1024 * 1024

/** Maximum raw zip bundle for account import (10 MiB). */
const val MAX_IMPORT_BODY_BYTES: Int = 10 * 1024 * 1024

/** Fixed `Retry-After` (seconds) advertised on queue-full `503`s. */
const val QUEUE_FULL_RETRY_AFTER_SECONDS: Int = 30

private val JOB_STATUSES: Set<String> = setOf(
    StudioJob.QUEUED,
    StudioJob.RUNNING,
    StudioJob.DONE,
    StudioJob.FAILED,
    StudioJob.CANCELLED,
)

/**
 * Reads the request body up to [maxBytes] bytes. Over-limit
 * bodies answer `413` and return null without buffering the
 * rest; callers return immediately on null.
 */
internal suspend fun ApplicationCall.receiveBytesLimited(maxBytes: Int): ByteArray? {
    val channel = receiveChannel()
    val out = java.io.ByteArrayOutputStream()
    val buffer = ByteArray(8192)
    var total = 0
    while (true) {
        val read = channel.readAvailable(buffer)
        if (read == -1) break
        if (read > 0) {
            total += read
            if (total > maxBytes) {
                respondText(
                    Json.encodeToString(ApiError("request body too large")),
                    ContentType.Application.Json,
                    HttpStatusCode.PayloadTooLarge,
                )
                return null
            }
            out.write(buffer, 0, read)
        }
    }
    return out.toByteArray()
}

/** Text variant of [receiveBytesLimited]. */
internal suspend fun ApplicationCall.receiveTextLimited(maxBytes: Int): String? =
    receiveBytesLimited(maxBytes)?.decodeToString()

/**
 * Fail-closed bind guard: binding beyond loopback requires a
 * session token. The CLI always resolves one; this protects
 * direct embeddings of [StudioServer].
 */
internal fun requireTokenForHost(host: String, authToken: String?) {
    val loopback = host == "127.0.0.1" ||
        host.equals("localhost", ignoreCase = true) ||
        host == "::1"
    check(loopback || !authToken.isNullOrBlank()) {
        "refusing to bind $host without a studio token: pass --token or keep the default loopback bind"
    }
}

@Serializable
private data class Health(val status: String = "ok")

/** Rate-limit knobs for [registerStudioRoutes] (fix-batch §3.4). */
data class StudioRouteOptions(
    val rateLimit: RateLimitConfig = RateLimitConfig(),
    val limiter: StudioRateLimiter? = null,
)

/**
 * The studio API routes (§14.5): health, projects CRUD, static
 * shell assets, and render jobs (submit, status, SSE progress,
 * artifacts). When [authToken] is set, every API route except
 * health requires it in the `X-Studio-Token` header (constant-time
 * comparison, §14.6). Job routes are registered when [jobs] is
 * provided; [workspaceRoot] scopes render request paths.
 */
@Suppress("LongParameterList")
fun Application.registerStudioRoutes(
    store: ProjectStore,
    authToken: String? = null,
    assetsDir: Path? = null,
    jobs: JobService? = null,
    workspaceRoot: Path? = null,
    accountStore: AccountStore? = null,
    audio: StudioAudioServices? = null,
    options: StudioRouteOptions = StudioRouteOptions(),
) {
    registerStudioRoutesImpl(store, authToken, assetsDir, jobs, workspaceRoot, accountStore, audio, options)
}

@Suppress("LongParameterList", "LongMethod", "CyclomaticComplexMethod")
private fun Application.registerStudioRoutesImpl(
    store: ProjectStore,
    authToken: String?,
    assetsDir: Path?,
    jobs: JobService?,
    workspaceRoot: Path?,
    accountStore: AccountStore?,
    audio: StudioAudioServices?,
    options: StudioRouteOptions,
) {
    installStudioRateLimit(options.rateLimit, authToken, options.limiter)
    val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    // P2 hardening: nosniff + a CSP fitted to the served shells
    // and vendored engines on every response (API, SSE, static).
    install(DefaultHeaders) {
        header(
            "Content-Security-Policy",
            "default-src 'self'; " +
                "script-src 'self' 'unsafe-inline' 'unsafe-eval' 'wasm-unsafe-eval' blob:; " +
                "style-src 'self' 'unsafe-inline'; " +
                "img-src 'self' data: blob:; " +
                "font-src 'self' data:; " +
                "connect-src 'self'; " +
                "object-src 'none'; " +
                "base-uri 'self'; " +
                "frame-ancestors 'none'",
        )
        header("X-Content-Type-Options", "nosniff")
    }

    suspend fun ApplicationCall.requireStudioToken(): Boolean = checkStudioToken(authToken, json)

    routing {
        get("/assets/i18n/{lang}") {
            val lang = call.parameters["lang"].orEmpty().removeSuffix(".json")
            val known = lang == "en" || lang == "es"
            val text = if (known) {
                StudioServer::class.java.classLoader.getResourceAsStream("i18n/$lang.json")
                    ?.bufferedReader()?.use { it.readText() }
            } else {
                null
            }
            if (text == null) {
                call.respondText(json.encodeToString(ApiError("unknown language: $lang")), ContentType.Application.Json, HttpStatusCode.NotFound)
            } else {
                call.respondText(text, ContentType.Application.Json)
            }
        }
        if (assetsDir != null) {
            get("/") {
                val index = assetsDir.resolve("index.html")
                if (Files.isRegularFile(index)) {
                    call.respondFile(index.toFile())
                } else {
                    call.respondText(json.encodeToString(ApiError("studio web shell not built yet")), ContentType.Application.Json, HttpStatusCode.NotFound)
                }
            }
            get("/assets/{path...}") {
                val relative = call.parameters.getAll("path")?.joinToString("/").orEmpty()
                val root = assetsDir.toAbsolutePath().normalize()
                val target = root.resolve(relative).normalize()
                if (!target.startsWith(root) || !Files.isRegularFile(target)) {
                    call.respondText(json.encodeToString(ApiError("asset not found: $relative")), ContentType.Application.Json, HttpStatusCode.NotFound)
                } else {
                    call.respondFile(target.toFile())
                }
            }
            // Bundle files are also served at the root: index.html
            // references its script relatively (webApp.js), which
            // must resolve both when the bundle is served standalone
            // from its own directory and under /assets/ here. API
            // routes are registered with literal prefixes and win
            // over this wildcard; unknown api/ paths stay JSON 404.
            // Unknown GET client routes fall back to the shell
            // (idea 45, see isSpaFallbackPath); file-like paths
            // and traversal stay JSON 404.
            get("/{path...}") {
                val relative = call.parameters.getAll("path")
                    ?.joinToString("/")
                    .orEmpty()
                val root = assetsDir.toAbsolutePath().normalize()
                val target = root.resolve(relative).normalize()
                val index = assetsDir.resolve("index.html")
                if (
                    relative.isNotEmpty() &&
                    target.startsWith(root) &&
                    Files.isRegularFile(target)
                ) {
                    call.respondFile(target.toFile())
                } else if (
                    target.startsWith(root) &&
                    isSpaFallbackPath(relative) &&
                    Files.isRegularFile(index)
                ) {
                    call.respondFile(index.toFile())
                } else {
                    call.respondText(
                        json.encodeToString(ApiError("asset not found: $relative")),
                        ContentType.Application.Json,
                        HttpStatusCode.NotFound,
                    )
                }
            }
        }
        get("/api/health") {
            call.respondText(json.encodeToString(Health()), ContentType.Application.Json)
        }

        if (accountStore != null) {
            studioAccountRoutes(accountStore, authToken, json)
        }

        studioThemeRoutes(authToken = authToken, json = json)

        studioAudioRoutes(audio ?: StudioAudioServices.defaults(), authToken, json)

        studioScriptRoutes(
            workspaceRoot = workspaceRoot,
            accountStore = accountStore,
            authToken = authToken,
            json = json,
        )

        workspaceRoot?.let { root ->
            studioPipelineRadarRoutes(root, accountStore, jobs, authToken, json)
            studioRecipeRoutes(root, authToken, json)
            studioLearnRoutes(root, authToken, json)
        }

        val openApiDescriptors = mutableListOf<ApiRouteDescriptor>()
        openApiDescriptors +=
            studioCoreRouteDescriptors(
                includeJobs = jobs != null && workspaceRoot != null,
            )
        if (accountStore != null) openApiDescriptors += accountRouteDescriptors
        openApiDescriptors += themeRouteDescriptors
        openApiDescriptors += audioRouteDescriptors
        if (workspaceRoot != null) openApiDescriptors += exportRouteDescriptors
        openApiDescriptors += scriptRouteDescriptors(includeWorkspace = workspaceRoot != null)
        if (workspaceRoot != null) {
            openApiDescriptors += pipelineRadarRouteDescriptors(includeRun = jobs != null)
            openApiDescriptors += recipeRouteDescriptors
            openApiDescriptors += learnRouteDescriptors
        }
        openApiDescriptors += openApiRouteDescriptor
        studioOpenApiRoutes(openApiDescriptors, authToken, json)

        workspaceRoot?.let { root ->
            studioExportRoutes(root, accountStore, authToken, json)
        }

        val jobService = jobs
        if (jobService != null && workspaceRoot != null) {
            post("/api/render") {
                if (!call.requireStudioToken()) {
                    return@post
                }
                val bodyText = call.receiveTextLimited(MAX_JSON_BODY_BYTES)
                if (bodyText == null) {
                    return@post
                }
                val decoded = runCatching { json.decodeFromString<RenderRequest>(bodyText) }
                val decodeError = decoded.exceptionOrNull()
                if (decodeError != null) {
                    call.respondText(
                        json.encodeToString(ApiError("invalid render request: ${decodeError.message}")),
                        ContentType.Application.Json,
                        HttpStatusCode.BadRequest,
                    )
                    return@post
                }
                val request = decoded.getOrThrow()
                var spec: RenderSpec? = null
                try {
                    spec = RenderRequests.resolve(workspaceRoot, request)
                } catch (error: IllegalArgumentException) {
                    call.respondText(
                        json.encodeToString(ApiError(error.message ?: "bad request")),
                        ContentType.Application.Json,
                        HttpStatusCode.BadRequest,
                    )
                }
                if (spec == null) {
                    return@post
                }
                val resolvedSpec: RenderSpec = spec
                val submitted = runCatching { jobService.submit(resolvedSpec) }
                val fullError = submitted.exceptionOrNull() as? QueueFullException
                if (fullError != null) {
                    call.response.header(HttpHeaders.RetryAfter, QUEUE_FULL_RETRY_AFTER_SECONDS.toString())
                    call.respondText(
                        json.encodeToString(ApiError(fullError.message ?: "job queue full")),
                        ContentType.Application.Json,
                        HttpStatusCode.ServiceUnavailable,
                    )
                    return@post
                }
                val accepted = submitted.getOrThrow()
                call.respondText(json.encodeToString(accepted), ContentType.Application.Json, HttpStatusCode.Accepted)
            }
            get("/api/jobs") {
                if (!call.requireStudioToken()) return@get
                val status = call.request.queryParameters["status"]
                if (status != null && status !in JOB_STATUSES) {
                    call.respondText(
                        json.encodeToString(ApiError("invalid status filter: $status")),
                        ContentType.Application.Json,
                        HttpStatusCode.BadRequest,
                    )
                    return@get
                }
                val limitParam = call.request.queryParameters["limit"]
                val limit = if (limitParam == null) {
                    DEFAULT_LIST_LIMIT
                } else {
                    limitParam.toIntOrNull()
                }
                if (limit == null || limit !in 1..MAX_LIST_LIMIT) {
                    call.respondText(
                        json.encodeToString(
                            ApiError("invalid limit: ${limitParam ?: ""} (expected 1..$MAX_LIST_LIMIT)"),
                        ),
                        ContentType.Application.Json,
                        HttpStatusCode.BadRequest,
                    )
                    return@get
                }
                call.respondText(
                    json.encodeToString(jobService.list(status = status, limit = limit)),
                    ContentType.Application.Json,
                )
            }
            post("/api/jobs/{id}/cancel") {
                if (!call.requireStudioToken()) return@post
                val id = call.parameters["id"].orEmpty()
                val cancelled = try {
                    jobService.cancel(id)
                } catch (error: IllegalArgumentException) {
                    call.respondText(
                        json.encodeToString(ApiError(error.message ?: "bad request")),
                        ContentType.Application.Json,
                        HttpStatusCode.BadRequest,
                    )
                    return@post
                }
                if (cancelled == null) {
                    call.respondText(
                        json.encodeToString(ApiError("job not found: $id")),
                        ContentType.Application.Json,
                        HttpStatusCode.NotFound,
                    )
                } else {
                    call.respondText(json.encodeToString(cancelled), ContentType.Application.Json)
                }
            }
            get("/api/jobs/{id}") {
                if (!call.requireStudioToken()) return@get
                val id = call.parameters["id"].orEmpty()
                val job = try {
                    jobService.get(id)
                } catch (error: IllegalArgumentException) {
                    call.respondText(json.encodeToString(ApiError(error.message ?: "bad request")), ContentType.Application.Json, HttpStatusCode.BadRequest)
                    return@get
                }
                if (job == null) {
                    call.respondText(json.encodeToString(ApiError("job not found: $id")), ContentType.Application.Json, HttpStatusCode.NotFound)
                } else {
                    call.respondText(json.encodeToString(job), ContentType.Application.Json)
                }
            }
            get("/api/jobs/{id}/events") {
                if (!call.requireStudioToken()) return@get
                val id = call.parameters["id"].orEmpty()
                val job = try {
                    jobService.get(id)
                } catch (error: IllegalArgumentException) {
                    call.respondText(json.encodeToString(ApiError(error.message ?: "bad request")), ContentType.Application.Json, HttpStatusCode.BadRequest)
                    return@get
                }
                if (job == null) {
                    call.respondText(json.encodeToString(ApiError("job not found: $id")), ContentType.Application.Json, HttpStatusCode.NotFound)
                    return@get
                }
                call.response.header(HttpHeaders.CacheControl, "no-cache")
                call.respondTextWriter(ContentType.Text.EventStream) {
                    jobService.events(id).collect { state ->
                        write("event: job\ndata: ${json.encodeToString(state)}\n\n")
                        flush()
                    }
                }
            }
            get("/api/jobs/{id}/artifacts/{path...}") {
                if (!call.requireStudioToken()) return@get
                val id = call.parameters["id"].orEmpty()
                val relative = call.parameters.getAll("path")?.joinToString("/").orEmpty()
                val file = try {
                    jobService.artifact(id, relative)
                } catch (error: IllegalArgumentException) {
                    call.respondText(json.encodeToString(ApiError(error.message ?: "bad request")), ContentType.Application.Json, HttpStatusCode.BadRequest)
                    return@get
                }
                if (file == null) {
                    call.respondText(json.encodeToString(ApiError("artifact not found: $relative")), ContentType.Application.Json, HttpStatusCode.NotFound)
                } else {
                    call.respondFile(file.toFile())
                }
            }
        }

        get("/api/projects") {
            if (authToken != null && !tokenMatches(authToken, call.request.headers[STUDIO_TOKEN_HEADER])) {
                call.respondText(json.encodeToString(ApiError("unauthorized")), ContentType.Application.Json, HttpStatusCode.Unauthorized)
                return@get
            }
            call.respondText(json.encodeToString(store.list()), ContentType.Application.Json)
        }
        post("/api/projects") {
            if (authToken != null && !tokenMatches(authToken, call.request.headers[STUDIO_TOKEN_HEADER])) {
                call.respondText(json.encodeToString(ApiError("unauthorized")), ContentType.Application.Json, HttpStatusCode.Unauthorized)
                return@post
            }
            try {
                val draft = json.decodeFromString<StudioProjectDraft>(call.receiveTextLimited(MAX_JSON_BODY_BYTES) ?: return@post)
                call.respondText(json.encodeToString(store.create(draft)), ContentType.Application.Json, HttpStatusCode.Created)
            } catch (error: IllegalArgumentException) {
                call.respondText(json.encodeToString(ApiError(error.message ?: "bad request")), ContentType.Application.Json, HttpStatusCode.BadRequest)
            }
        }
        get("/api/projects/{id}") {
            if (authToken != null && !tokenMatches(authToken, call.request.headers[STUDIO_TOKEN_HEADER])) {
                call.respondText(json.encodeToString(ApiError("unauthorized")), ContentType.Application.Json, HttpStatusCode.Unauthorized)
                return@get
            }
            val id = call.parameters["id"].orEmpty()
            try {
                val project = store.get(id)
                if (project == null) {
                    call.respondText(json.encodeToString(ApiError("project not found: $id")), ContentType.Application.Json, HttpStatusCode.NotFound)
                } else {
                    call.respondText(json.encodeToString(project), ContentType.Application.Json)
                }
            } catch (error: IllegalArgumentException) {
                call.respondText(json.encodeToString(ApiError(error.message ?: "bad request")), ContentType.Application.Json, HttpStatusCode.BadRequest)
            }
        }
        put("/api/projects/{id}") {
            if (authToken != null && !tokenMatches(authToken, call.request.headers[STUDIO_TOKEN_HEADER])) {
                call.respondText(json.encodeToString(ApiError("unauthorized")), ContentType.Application.Json, HttpStatusCode.Unauthorized)
                return@put
            }
            val id = call.parameters["id"].orEmpty()
            try {
                val body = json.decodeFromString<StudioProject>(call.receiveTextLimited(MAX_JSON_BODY_BYTES) ?: return@put)
                call.respondText(json.encodeToString(store.save(body.copy(id = id))), ContentType.Application.Json)
            } catch (error: IllegalArgumentException) {
                call.respondText(json.encodeToString(ApiError(error.message ?: "bad request")), ContentType.Application.Json, HttpStatusCode.BadRequest)
            }
        }
        delete("/api/projects/{id}") {
            if (authToken != null && !tokenMatches(authToken, call.request.headers[STUDIO_TOKEN_HEADER])) {
                call.respondText(json.encodeToString(ApiError("unauthorized")), ContentType.Application.Json, HttpStatusCode.Unauthorized)
                return@delete
            }
            val id = call.parameters["id"].orEmpty()
            try {
                if (store.delete(id)) {
                    call.respond(HttpStatusCode.NoContent)
                } else {
                    call.respondText(json.encodeToString(ApiError("project not found: $id")), ContentType.Application.Json, HttpStatusCode.NotFound)
                }
            } catch (error: IllegalArgumentException) {
                call.respondText(json.encodeToString(ApiError(error.message ?: "bad request")), ContentType.Application.Json, HttpStatusCode.BadRequest)
            }
        }
    }
}

/**
 * SPA-fallback eligibility for the root wildcard (idea 45): a
 * client route, not an API path and not a file-like request.
 * File-like means any dot in the last segment: bundlers emit
 * arbitrary extensions, so an allowlist would misroute missing
 * `.wasm`/`.map` files to the shell; client routes are dot-free
 * segment names by convention. Encoded or plain traversal
 * segments are never eligible.
 */
private fun isSpaFallbackPath(relative: String): Boolean {
    if (relative.isEmpty()) return false
    val segments = relative.split('/')
    val apiPath = segments.firstOrNull() == "api"
    val traversal =
        segments.any { segment ->
            segment == ".." ||
                segment.contains('\\') ||
                segment.contains("%2e", ignoreCase = true) ||
                segment.contains("%2f", ignoreCase = true) ||
                segment.contains("%5c", ignoreCase = true)
        }
    val fileLike = segments.lastOrNull()?.contains('.') == true
    return !apiPath && !traversal && !fileLike
}

/**
 * Blocking Ktor CIO server for the studio API, bound to localhost
 * by default (§14.6). [authToken] protects the API routes when set.
 * Projects persist under `[workspaceRoot]/projects`, jobs under
 * `[workspaceRoot]/jobs`; the tunnel mechanism lands in a later
 * unit.
 */
@Suppress("LongParameterList") // pre-existing knobs plus the queue admission cap
class StudioServer(
    private val workspaceRoot: Path,
    private val port: Int = DEFAULT_PORT,
    private val host: String = DEFAULT_HOST,
    private val authToken: String? = null,
    private val assetsDir: Path? = null,
    private val jobConcurrency: Int = 1,
    private val colabEnabled: Boolean = false,
    private val maxQueuedJobs: Int = DEFAULT_MAX_QUEUED_JOBS,
    private val rateLimit: RateLimitConfig = RateLimitConfig(),
) {
    fun start() {
        requireTokenForHost(host, authToken)
        val store = ProjectStore(workspaceRoot.resolve("projects"))
        val accounts = FileAccountStore(workspaceRoot)
        val jobsRef = AtomicReference<JobService?>()
        val jobs =
            JobService(
                workspaceRoot,
                LocalRenderRunner(
                    workspaceRoot,
                    isCancelled = { spec ->
                        spec.jobId.isNotEmpty() && jobsRef.get()?.get(spec.jobId)?.status == StudioJob.CANCELLED
                    },
                ),
                concurrency = jobConcurrency,
                remoteRunner = if (colabEnabled) ColabRenderRunner(workspaceRoot) else null,
                maxQueuedJobs = maxQueuedJobs,
                pipelineAccountStore = accounts,
            )
        jobsRef.set(jobs)
        val audio = StudioAudioServices.defaults(workspaceRoot.resolve("cache").resolve("audio"))
        embeddedServer(CIO, port = port, host = host) {
            registerStudioRoutes(
                store,
                authToken,
                assetsDir,
                jobs,
                workspaceRoot,
                accounts,
                audio,
                options = StudioRouteOptions(rateLimit = rateLimit),
            )
        }.start(wait = true)
    }

    companion object {
        const val DEFAULT_PORT = 8080
        const val DEFAULT_HOST = "127.0.0.1"
    }
}

/**
 * OpenAPI descriptors for the routes registered inline in
 * [registerStudioRoutesImpl]: health and projects always, the
 * render/jobs surface only when a job service and workspace
 * root are configured (mirrors the registration condition).
 */
internal val studioAlwaysRouteDescriptors =
    listOf(
        ApiRouteDescriptor(
            method = "GET",
            path = "/api/health",
            summary = "Service health",
            response = Health.serializer(),
            requiresAuth = false,
        ),
        ApiRouteDescriptor(
            method = "GET",
            path = "/api/projects",
            summary = "List projects",
            response = ListSerializer(StudioProject.serializer()),
        ),
        ApiRouteDescriptor(
            method = "POST",
            path = "/api/projects",
            summary = "Create project",
            request = StudioProjectDraft.serializer(),
            response = StudioProject.serializer(),
            successStatus = HttpStatusCode.Created,
            successDescription = "Created",
            errors = mapOf(HttpStatusCode.BadRequest to "Bad Request"),
        ),
        ApiRouteDescriptor(
            method = "GET",
            path = "/api/projects/{id}",
            summary = "Get project",
            response = StudioProject.serializer(),
            errors = mapOf(HttpStatusCode.BadRequest to "Bad Request", HttpStatusCode.NotFound to "Not Found"),
        ),
        ApiRouteDescriptor(
            method = "PUT",
            path = "/api/projects/{id}",
            summary = "Save project",
            request = StudioProjectDraft.serializer(),
            response = StudioProject.serializer(),
            errors = mapOf(HttpStatusCode.BadRequest to "Bad Request", HttpStatusCode.NotFound to "Not Found"),
        ),
        ApiRouteDescriptor(
            method = "DELETE",
            path = "/api/projects/{id}",
            summary = "Delete project",
            successStatus = HttpStatusCode.NoContent,
            successDescription = "No Content",
            errors = mapOf(HttpStatusCode.BadRequest to "Bad Request", HttpStatusCode.NotFound to "Not Found"),
        ),
    )

internal val studioJobRouteDescriptors =
    listOf(
        ApiRouteDescriptor(
            method = "POST",
            path = "/api/render",
            summary = "Enqueue render job",
            request = RenderRequest.serializer(),
            response = StudioJob.serializer(),
            successStatus = HttpStatusCode.Accepted,
            successDescription = "Accepted",
            errors =
                mapOf(
                    HttpStatusCode.BadRequest to "Bad Request",
                    HttpStatusCode.ServiceUnavailable to "Job queue full",
                ),
        ),
        ApiRouteDescriptor(
            method = "GET",
            path = "/api/jobs",
            summary = "List jobs",
            response = ListSerializer(StudioJob.serializer()),
            queryParams = listOf(ApiQueryParam("status"), ApiQueryParam("limit", "integer")),
        ),
        ApiRouteDescriptor(
            method = "POST",
            path = "/api/jobs/{id}/cancel",
            summary = "Cancel job",
            response = StudioJob.serializer(),
            errors = mapOf(HttpStatusCode.BadRequest to "Bad Request", HttpStatusCode.NotFound to "Not Found"),
        ),
        ApiRouteDescriptor(
            method = "GET",
            path = "/api/jobs/{id}",
            summary = "Get job status",
            response = StudioJob.serializer(),
            errors = mapOf(HttpStatusCode.BadRequest to "Bad Request", HttpStatusCode.NotFound to "Not Found"),
        ),
        ApiRouteDescriptor(
            method = "GET",
            path = "/api/jobs/{id}/events",
            summary = "Job progress event stream",
            responseKind = ApiResponseKind.EVENT_STREAM,
            errors = mapOf(HttpStatusCode.BadRequest to "Bad Request", HttpStatusCode.NotFound to "Not Found"),
        ),
        ApiRouteDescriptor(
            method = "GET",
            path = "/api/jobs/{id}/artifacts/{path...}",
            summary = "Download job artifact",
            responseKind = ApiResponseKind.BINARY,
            errors = mapOf(HttpStatusCode.BadRequest to "Bad Request", HttpStatusCode.NotFound to "Not Found"),
        ),
    )

internal fun studioCoreRouteDescriptors(includeJobs: Boolean): List<ApiRouteDescriptor> =
    if (includeJobs) studioAlwaysRouteDescriptors + studioJobRouteDescriptors else studioAlwaysRouteDescriptors
