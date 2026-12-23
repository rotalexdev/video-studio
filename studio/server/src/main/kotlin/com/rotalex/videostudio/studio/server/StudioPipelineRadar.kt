package com.rotalex.videostudio.studio.server

import com.rotalex.videostudio.core.accounts.FileAccountStore
import com.rotalex.videostudio.core.domain.PipelinePlanReport
import com.rotalex.videostudio.core.domain.PipelineRunReport
import com.rotalex.videostudio.core.domain.RadarReport
import com.rotalex.videostudio.core.domain.RadarTopicsReport
import com.rotalex.videostudio.core.domain.RoutingReport
import com.rotalex.videostudio.core.domain.ports.AccountStore
import com.rotalex.videostudio.core.engine.pipeline.PipelinePlanner
import com.rotalex.videostudio.core.engine.radar.MetricsRadar
import com.rotalex.videostudio.core.engine.router.IdeaRouter
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.call
import io.ktor.server.response.header
import io.ktor.server.response.respondText
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.nio.file.Files
import java.nio.file.Path

/** Maximum size of a stored pipeline report served by the API (5 MiB). */
const val MAX_PIPELINE_REPORT_BYTES: Long = 5L * 1024 * 1024

/**
 * The `POST /api/pipeline/plan` body: the stage selection,
 * mirroring the CLI subcommand names (`pipeline`, `pre-render`,
 * `daily`, `weekly`, `all`).
 */
@Serializable
data class PipelinePlanRequest(
    val stage: String,
)

/**
 * The `POST /api/pipeline/run` body: stage selections mirroring
 * the CLI subcommands, plus the strict/resume modes. No paths.
 */
@Serializable
data class PipelineRunRequest(
    val stages: List<String>,
    val strict: Boolean = false,
    val resume: Boolean = false,
)

/**
 * Pipeline and radar read API (idea 48): the pipeline plan
 * (dry-run), the last stored execution report, and read-only
 * radar route/metrics/topics over the server workspace. Pipeline
 * execution itself stays CLI-only (idea 50); nothing here writes
 * to the workspace, synthesizes metrics, or regenerates radar
 * snapshots.
 */
fun Route.studioPipelineRadarRoutes(
    workspaceRoot: Path,
    accountStore: AccountStore?,
    jobs: JobService?,
    authToken: String?,
    json: Json,
) {
    val store = accountStore ?: FileAccountStore(workspaceRoot)
    pipelinePlanRoute(store, authToken, json)
    pipelineReportRoute(workspaceRoot, authToken, json)
    radarRouteRoute(workspaceRoot, authToken, json)
    radarMetricsRoute(workspaceRoot, authToken, json)
    radarTopicsRoute(workspaceRoot, authToken, json)
    if (jobs != null) {
        pipelineRunRoute(store, jobs, authToken, json)
    }
}

@Suppress("UnreachableCode") // detekt false positive after checkStudioToken in routing lambdas
private fun Route.pipelineRunRoute(
    accountStore: AccountStore,
    jobs: JobService,
    authToken: String?,
    json: Json,
) {
    post("/api/pipeline/run") {
        if (!call.checkStudioToken(authToken, json)) return@post
        try {
            val bodyText = call.receiveTextLimited(MAX_JSON_BODY_BYTES) ?: return@post
            val request = strictScriptJson.decodeFromString<PipelineRunRequest>(bodyText)
            val stages = expandedStages(request.stages)
            if (readAccountCount(accountStore) == 0) {
                throw ScriptApiException(
                    HttpStatusCode.Conflict,
                    "No accounts configured. Use `account add <id>` or `account import <file.zip>`.",
                )
            }
            val job =
                try {
                    jobs.submitPipeline(stages, request.strict, request.resume)
                } catch (error: QueueFullException) {
                    call.response.header(HttpHeaders.RetryAfter, QUEUE_FULL_RETRY_AFTER_SECONDS.toString())
                    throw ScriptApiException(HttpStatusCode.ServiceUnavailable, error.message.orEmpty(), error)
                }
            call.respondText(
                json.encodeToString(job),
                ContentType.Application.Json,
                HttpStatusCode.Accepted,
            )
        } catch (error: ScriptApiException) {
            call.respondScriptError(json, error)
        } catch (error: SerializationException) {
            call.respondScriptError(json, error)
        }
    }
}

@Suppress("UnreachableCode") // detekt false positive after checkStudioToken in routing lambdas
private fun Route.pipelinePlanRoute(
    accountStore: AccountStore,
    authToken: String?,
    json: Json,
) {
    post("/api/pipeline/plan") {
        if (!call.checkStudioToken(authToken, json)) return@post
        try {
            val bodyText = call.receiveTextLimited(MAX_JSON_BODY_BYTES) ?: return@post
            val request = strictScriptJson.decodeFromString<PipelinePlanRequest>(bodyText)
            val stages = pipelineStagesFor(request.stage)
            val accounts = readAccountCount(accountStore)
            val report = PipelinePlanner().buildReport(stages, accounts = accounts, dryRun = true)
            call.respondText(json.encodeToString(report), ContentType.Application.Json)
        } catch (error: ScriptApiException) {
            call.respondScriptError(json, error)
        } catch (error: SerializationException) {
            call.respondScriptError(json, error)
        }
    }
}

@Suppress("UnreachableCode") // detekt false positive after checkStudioToken in routing lambdas
private fun Route.pipelineReportRoute(
    workspaceRoot: Path,
    authToken: String?,
    json: Json,
) {
    get("/api/pipeline/report") {
        if (!call.checkStudioToken(authToken, json)) return@get
        try {
            val file = workspaceRoot.resolve("fabrica-guiones").resolve("reportes").resolve("pipeline.json")
            if (!Files.isRegularFile(file)) {
                throw ScriptApiException(
                    HttpStatusCode.NotFound,
                    "pipeline report not found — run the pipeline from the CLI",
                )
            }
            val report = readPipelineReport(file, json)
            call.respondText(json.encodeToString(report), ContentType.Application.Json)
        } catch (error: ScriptApiException) {
            call.respondScriptError(json, error)
        }
    }
}

@Suppress("UnreachableCode") // detekt false positive after checkStudioToken in routing lambdas
private fun Route.radarRouteRoute(
    workspaceRoot: Path,
    authToken: String?,
    json: Json,
) {
    get("/api/radar/route") {
        if (!call.checkStudioToken(authToken, json)) return@get
        try {
            val ep =
                thresholdQuery(
                    call.request.queryParameters["epThreshold"],
                    "epThreshold",
                    IdeaRouter.DEFAULT_EP_THRESHOLD,
                )
            val ref =
                thresholdQuery(
                    call.request.queryParameters["refThreshold"],
                    "refThreshold",
                    IdeaRouter.DEFAULT_REF_THRESHOLD,
                )
            val destinations = scriptDestinations(workspaceRoot)
            val report = IdeaRouter().routePayload(workspaceRoot, destinations, ep, ref)
            call.respondText(json.encodeToString(report), ContentType.Application.Json)
        } catch (error: ScriptApiException) {
            call.respondScriptError(json, error)
        }
    }
}

@Suppress("UnreachableCode") // detekt false positive after checkStudioToken in routing lambdas
private fun Route.radarMetricsRoute(
    workspaceRoot: Path,
    authToken: String?,
    json: Json,
) {
    get("/api/radar/metrics") {
        if (!call.checkStudioToken(authToken, json)) return@get
        try {
            val csvFile = workspaceRoot.resolve("fabrica-guiones").resolve("metricas").resolve("metricas.csv")
            if (!Files.isRegularFile(csvFile)) {
                throw ScriptApiException(
                    HttpStatusCode.NotFound,
                    "metricas.csv does not exist — run first: video-studio radar metrics --init",
                )
            }
            val rows = readMetricRows(csvFile)
            if (rows.isEmpty()) {
                throw ScriptApiException(
                    HttpStatusCode.NotFound,
                    "metricas.csv has no loaded rows yet — export the platform metrics and fill the template",
                )
            }
            val report = MetricsRadar().buildReport(rows)
            call.respondText(json.encodeToString(report), ContentType.Application.Json)
        } catch (error: ScriptApiException) {
            call.respondScriptError(json, error)
        }
    }
}

@Suppress("UnreachableCode") // detekt false positive after checkStudioToken in routing lambdas
private fun Route.radarTopicsRoute(
    workspaceRoot: Path,
    authToken: String?,
    json: Json,
) {
    get("/api/radar/topics") {
        if (!call.checkStudioToken(authToken, json)) return@get
        try {
            val latest =
                latestRadarSnapshot(workspaceRoot)
                    ?: throw ScriptApiException(
                        HttpStatusCode.NotFound,
                        "no radar snapshot found — run `video-studio radar topics` from the CLI first",
                    )
            val report = readRadarTopicsReport(latest, json)
            call.respondText(json.encodeToString(report), ContentType.Application.Json)
        } catch (error: ScriptApiException) {
            call.respondScriptError(json, error)
        }
    }
}

/**
 * OpenAPI descriptors for the pipeline/radar routes; the run
 * route only when a job service is registered (mirrors the
 * registration condition).
 */
internal val pipelineRadarAlwaysDescriptors =
    listOf(
        ApiRouteDescriptor(
            method = "POST",
            path = "/api/pipeline/plan",
            summary = "Pipeline dry-run plan",
            request = PipelinePlanRequest.serializer(),
            response = PipelinePlanReport.serializer(),
            errors = mapOf(HttpStatusCode.BadRequest to "Bad Request"),
        ),
        ApiRouteDescriptor(
            method = "GET",
            path = "/api/pipeline/report",
            summary = "Last stored pipeline execution report",
            response = PipelineRunReport.serializer(),
            errors =
                mapOf(
                    HttpStatusCode.NotFound to "Not Found",
                    HttpStatusCode.InternalServerError to "Internal Server Error",
                ),
        ),
        ApiRouteDescriptor(
            method = "GET",
            path = "/api/radar/route",
            summary = "Route latest radar ideas",
            response = RoutingReport.serializer(),
            queryParams =
                listOf(
                    ApiQueryParam("epThreshold", "number"),
                    ApiQueryParam("refThreshold", "number"),
                ),
            errors = mapOf(HttpStatusCode.BadRequest to "Bad Request"),
        ),
        ApiRouteDescriptor(
            method = "GET",
            path = "/api/radar/metrics",
            summary = "Metrics radar report",
            response = RadarReport.serializer(),
            errors = mapOf(HttpStatusCode.NotFound to "Not Found"),
        ),
        ApiRouteDescriptor(
            method = "GET",
            path = "/api/radar/topics",
            summary = "Latest dated radar topics snapshot",
            response = RadarTopicsReport.serializer(),
            errors =
                mapOf(
                    HttpStatusCode.NotFound to "Not Found",
                    HttpStatusCode.InternalServerError to "Internal Server Error",
                ),
        ),
    )

internal val pipelineRunRouteDescriptor =
    ApiRouteDescriptor(
        method = "POST",
        path = "/api/pipeline/run",
        summary = "Enqueue pipeline execution job",
        request = PipelineRunRequest.serializer(),
        response = StudioJob.serializer(),
        successStatus = HttpStatusCode.Accepted,
        successDescription = "Accepted",
        errors =
            mapOf(
                HttpStatusCode.BadRequest to "Bad Request",
                HttpStatusCode.Conflict to "Conflict",
                HttpStatusCode.ServiceUnavailable to "Job queue full",
            ),
    )

internal fun pipelineRadarRouteDescriptors(includeRun: Boolean): List<ApiRouteDescriptor> =
    if (includeRun) pipelineRadarAlwaysDescriptors + pipelineRunRouteDescriptor else pipelineRadarAlwaysDescriptors
