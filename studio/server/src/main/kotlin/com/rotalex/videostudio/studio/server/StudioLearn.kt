package com.rotalex.videostudio.studio.server

import com.rotalex.videostudio.core.engine.learn.DecisionRulesLoader
import com.rotalex.videostudio.core.engine.learn.LearnLoop
import com.rotalex.videostudio.core.engine.learn.LearnReport
import com.rotalex.videostudio.core.engine.learn.LearnRulesException
import com.rotalex.videostudio.core.engine.recipe.RecipeCorruptException
import com.rotalex.videostudio.core.engine.recipe.RecipeStore
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.call
import io.ktor.server.response.respondText
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.nio.file.Files
import java.nio.file.Path

/**
 * Learn report API (idea 52): read-only script-metrics
 * evaluation computed in memory from the server workspace —
 * stored recipes, `metricas.csv` and the decision rules. The
 * route writes nothing; proposals only reach disk through the
 * CLI `learn evaluate`. Registered only with a workspace root.
 */
@Suppress("UnreachableCode") // detekt false positive after checkStudioToken in routing lambdas
fun Route.studioLearnRoutes(
    workspaceRoot: Path,
    authToken: String?,
    json: Json,
) {
    get("/api/learn/report") {
        if (!call.checkStudioToken(authToken, json)) return@get
        try {
            val report = buildLearnReport(workspaceRoot)
            call.respondText(json.encodeToString(report), ContentType.Application.Json)
        } catch (error: ScriptApiException) {
            call.respondScriptError(json, error)
        } catch (error: RecipeCorruptException) {
            call.respondScriptError(
                json,
                ScriptApiException(HttpStatusCode.InternalServerError, "recipe store is unreadable", error),
            )
        } catch (error: LearnRulesException) {
            call.respondScriptError(
                json,
                ScriptApiException(HttpStatusCode.InternalServerError, error.message.orEmpty(), error),
            )
        }
    }
}

private fun buildLearnReport(workspaceRoot: Path): LearnReport {
    val fabrica = workspaceRoot.resolve("fabrica-guiones")
    val rules = DecisionRulesLoader.load(workspaceRoot)
    val recipes = RecipeStore(fabrica.resolve("salidas")).listAll()
    val csvFile = fabrica.resolve("metricas").resolve("metricas.csv")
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
    return LearnLoop.evaluate(recipes, rows, rules)
}

/** OpenAPI descriptor for the learn route. */
internal val learnRouteDescriptors =
    listOf(
        ApiRouteDescriptor(
            method = "GET",
            path = "/api/learn/report",
            summary = "Script-metrics learn report (verdicts, comparisons, hook proposals)",
            response = LearnReport.serializer(),
            errors =
                mapOf(
                    HttpStatusCode.NotFound to "Not Found",
                    HttpStatusCode.InternalServerError to "Internal Server Error",
                ),
        ),
    )
