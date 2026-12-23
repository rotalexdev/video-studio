package com.rotalex.videostudio.studio.server

import com.rotalex.videostudio.core.domain.ThemeTokens
import com.rotalex.videostudio.core.engine.render.ThemeTokensLoader
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.call
import io.ktor.server.response.respondText
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
private data class ThemeAccounts(val accounts: List<String>)

/**
 * Theme API (§14.5): the bundled per-account M3 token packs from
 * [ThemeTokensLoader], so the web shell themes itself with exactly
 * the colors the render pipeline uses. Unknown accounts answer
 * `404` with the bundled list in the message.
 */
fun Route.studioThemeRoutes(
    loader: ThemeTokensLoader = ThemeTokensLoader(),
    authToken: String?,
    json: Json,
) {
    get("/api/theme") {
        if (!call.checkStudioToken(authToken, json)) return@get
        call.respondText(
            json.encodeToString(ThemeAccounts(ThemeTokensLoader.bundledAccounts())),
            ContentType.Application.Json,
        )
    }

    get("/api/theme/{account}") {
        if (!call.checkStudioToken(authToken, json)) return@get
        val account = call.parameters["account"].orEmpty()
        val tokens = try {
            loader.loadBundled(account)
        } catch (error: IllegalArgumentException) {
            call.respondText(
                json.encodeToString(ApiError(error.message ?: "unknown theme account: $account")),
                ContentType.Application.Json,
                HttpStatusCode.NotFound,
            )
            return@get
        }
        call.respondText(json.encodeToString(tokens), ContentType.Application.Json)
    }
}

/** OpenAPI descriptors for the theme routes. */
internal val themeRouteDescriptors =
    listOf(
        ApiRouteDescriptor(
            method = "GET",
            path = "/api/theme",
            summary = "List bundled theme accounts",
            response = ThemeAccounts.serializer(),
        ),
        ApiRouteDescriptor(
            method = "GET",
            path = "/api/theme/{account}",
            summary = "Bundled theme tokens for an account",
            response = ThemeTokens.serializer(),
            errors = mapOf(HttpStatusCode.NotFound to "Not Found"),
        ),
    )
