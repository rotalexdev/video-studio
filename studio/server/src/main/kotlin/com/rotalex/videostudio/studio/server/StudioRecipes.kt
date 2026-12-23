package com.rotalex.videostudio.studio.server

import com.rotalex.videostudio.core.domain.VideoRecipe
import com.rotalex.videostudio.core.engine.recipe.RecipeCorruptException
import com.rotalex.videostudio.core.engine.recipe.RecipeStore
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.call
import io.ktor.server.response.respondText
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.nio.file.Path

/**
 * Recipe read API (idea 51): stored per-video recipes from the
 * server workspace only — never from client-supplied paths.
 * Registered only with a workspace root, like the radar routes.
 */
@Suppress("UnreachableCode") // detekt false positive after checkStudioToken in routing lambdas
fun Route.studioRecipeRoutes(
    workspaceRoot: Path,
    authToken: String?,
    json: Json,
) {
    val store = RecipeStore(workspaceRoot.resolve("fabrica-guiones").resolve("salidas"))

    get("/api/recipes") {
        if (!call.checkStudioToken(authToken, json)) return@get
        try {
            val recipes = store.listAll()
            call.respondText(json.encodeToString(recipes), ContentType.Application.Json)
        } catch (error: RecipeCorruptException) {
            call.respondScriptError(
                json,
                ScriptApiException(HttpStatusCode.InternalServerError, "recipe store is unreadable", error),
            )
        }
    }

    get("/api/recipes/{slug}") {
        if (!call.checkStudioToken(authToken, json)) return@get
        try {
            val slug = call.parameters["slug"].orEmpty()
            val account = call.request.queryParameters["account"]
            val recipe = recipeForSlug(store.findBySlug(slug), slug, account)
            call.respondText(json.encodeToString(recipe), ContentType.Application.Json)
        } catch (error: ScriptApiException) {
            call.respondScriptError(json, error)
        } catch (error: RecipeCorruptException) {
            call.respondScriptError(
                json,
                ScriptApiException(HttpStatusCode.InternalServerError, "recipe store is unreadable", error),
            )
        }
    }
}

private fun recipeForSlug(
    matches: List<VideoRecipe>,
    slug: String,
    account: String?,
): VideoRecipe {
    val error =
        when {
            matches.isEmpty() -> ScriptApiException(HttpStatusCode.NotFound, "recipe not found: $slug")
            account == null && matches.size > 1 ->
                ScriptApiException(
                    HttpStatusCode.Conflict,
                    "multiple recipes for slug $slug; specify account",
                )
            account != null && matches.none { it.account == account } ->
                ScriptApiException(HttpStatusCode.NotFound, "recipe not found: $slug")
            else -> null
        }
    if (error != null) throw error
    return if (account == null) matches.single() else matches.single { it.account == account }
}

/** OpenAPI descriptors for the recipe routes. */
internal val recipeRouteDescriptors =
    listOf(
        ApiRouteDescriptor(
            method = "GET",
            path = "/api/recipes",
            summary = "List stored recipes sorted by account and slug",
            response = ListSerializer(VideoRecipe.serializer()),
            errors = mapOf(HttpStatusCode.InternalServerError to "Internal Server Error"),
        ),
        ApiRouteDescriptor(
            method = "GET",
            path = "/api/recipes/{slug}",
            summary = "Show one stored recipe by slug",
            response = VideoRecipe.serializer(),
            queryParams = listOf(ApiQueryParam("account")),
            errors =
                mapOf(
                    HttpStatusCode.NotFound to "Not Found",
                    HttpStatusCode.Conflict to "Multiple recipes for this slug; specify account",
                    HttpStatusCode.InternalServerError to "Internal Server Error",
                ),
        ),
    )
