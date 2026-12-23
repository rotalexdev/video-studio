package com.rotalex.videostudio.studio.server

import com.rotalex.videostudio.core.domain.Account
import com.rotalex.videostudio.core.domain.AccountBundle
import com.rotalex.videostudio.core.domain.AccountValidation
import com.rotalex.videostudio.core.domain.ports.AccountStore
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.application.call
import io.ktor.server.response.header
import io.ktor.server.response.respond
import io.ktor.server.response.respondBytes
import io.ktor.server.response.respondText
import io.ktor.server.routing.Route
import io.ktor.server.routing.delete
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.put
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Accounts API (§14.5). Every route reuses the workspace
 * `AccountStore`: list/create/get/update/delete, validate, and the
 * same zip bundle format as `account export`/`account import`.
 * Import conflicts and rejected payloads answer `400`; unknown ids
 * answer `404`; a create over an existing id answers `409`.
 */
fun Route.studioAccountRoutes(
    accounts: AccountStore,
    authToken: String?,
    json: Json,
) {
    suspend fun ApplicationCall.guard(): Boolean = checkStudioToken(authToken, json)

    suspend fun ApplicationCall.respondError(status: HttpStatusCode, message: String) {
        respondText(
            json.encodeToString(ApiError(message)),
            ContentType.Application.Json,
            status,
        )
    }

    get("/api/accounts") {
        if (!call.guard()) return@get
        call.respondText(json.encodeToString(accounts.list()), ContentType.Application.Json)
    }

    post("/api/accounts") {
        if (!call.guard()) return@post
        val bundle = try {
            json.decodeFromString<AccountBundle>(
                call.receiveTextLimited(MAX_JSON_BODY_BYTES) ?: return@post,
            )
        } catch (error: Exception) {
            call.respondError(HttpStatusCode.BadRequest, "invalid account bundle: ${error.message}")
            return@post
        }
        val existing = try {
            accounts.get(bundle.account.id)
        } catch (error: IllegalArgumentException) {
            call.respondError(HttpStatusCode.BadRequest, error.message ?: "invalid account id")
            return@post
        }
        if (existing != null) {
            call.respondError(HttpStatusCode.Conflict, "account already exists: ${bundle.account.id}")
            return@post
        }
        try {
            accounts.create(bundle)
        } catch (error: IllegalArgumentException) {
            call.respondError(HttpStatusCode.BadRequest, error.message ?: "invalid account")
            return@post
        }
        call.respondText(json.encodeToString(bundle), ContentType.Application.Json, HttpStatusCode.Created)
    }

    post("/api/accounts/import") {
        if (!call.guard()) return@post
        val force = call.request.queryParameters["force"]?.equals("true", ignoreCase = true) == true
        val bytes = try {
            call.receiveBytesLimited(MAX_IMPORT_BODY_BYTES) ?: return@post
        } catch (error: Exception) {
            call.respondError(HttpStatusCode.BadRequest, "invalid bundle body: ${error.message}")
            return@post
        }
        val bundle = try {
            accounts.importBundle(bytes, force)
        } catch (error: IllegalArgumentException) {
            call.respondError(HttpStatusCode.BadRequest, error.message ?: "invalid account bundle")
            return@post
        }
        call.respondText(json.encodeToString(bundle), ContentType.Application.Json, HttpStatusCode.Created)
    }

    get("/api/accounts/{id}") {
        if (!call.guard()) return@get
        val id = call.parameters["id"].orEmpty()
        val bundle = try {
            accounts.get(id)
        } catch (error: IllegalArgumentException) {
            call.respondError(HttpStatusCode.BadRequest, error.message ?: "invalid account id")
            return@get
        }
        if (bundle == null) {
            call.respondError(HttpStatusCode.NotFound, "account not found: $id")
        } else {
            call.respondText(json.encodeToString(bundle), ContentType.Application.Json)
        }
    }

    put("/api/accounts/{id}") {
        if (!call.guard()) return@put
        val id = call.parameters["id"].orEmpty()
        val bundle = try {
            json.decodeFromString<AccountBundle>(
                call.receiveTextLimited(MAX_JSON_BODY_BYTES) ?: return@put,
            )
        } catch (error: Exception) {
            call.respondError(HttpStatusCode.BadRequest, "invalid account bundle: ${error.message}")
            return@put
        }
        if (bundle.account.id != id) {
            call.respondError(HttpStatusCode.BadRequest, "account id mismatch: expected $id")
            return@put
        }
        val existing = try {
            accounts.get(id)
        } catch (error: IllegalArgumentException) {
            call.respondError(HttpStatusCode.BadRequest, error.message ?: "invalid account id")
            return@put
        }
        if (existing == null) {
            call.respondError(HttpStatusCode.NotFound, "account not found: $id")
            return@put
        }
        try {
            accounts.update(id, bundle)
        } catch (error: IllegalArgumentException) {
            call.respondError(HttpStatusCode.BadRequest, error.message ?: "invalid account")
            return@put
        }
        call.respondText(json.encodeToString(bundle), ContentType.Application.Json)
    }

    delete("/api/accounts/{id}") {
        if (!call.guard()) return@delete
        val id = call.parameters["id"].orEmpty()
        val existing = try {
            accounts.get(id)
        } catch (error: IllegalArgumentException) {
            call.respondError(HttpStatusCode.BadRequest, error.message ?: "invalid account id")
            return@delete
        }
        if (existing == null) {
            call.respondError(HttpStatusCode.NotFound, "account not found: $id")
            return@delete
        }
        try {
            accounts.delete(id)
        } catch (error: IllegalArgumentException) {
            call.respondError(HttpStatusCode.BadRequest, error.message ?: "invalid account id")
            return@delete
        }
        call.respond(HttpStatusCode.NoContent)
    }

    post("/api/accounts/{id}/validate") {
        if (!call.guard()) return@post
        val id = call.parameters["id"].orEmpty()
        val bundle = try {
            accounts.get(id)
        } catch (error: IllegalArgumentException) {
            call.respondError(HttpStatusCode.BadRequest, error.message ?: "invalid account id")
            return@post
        }
        if (bundle == null) {
            call.respondError(HttpStatusCode.NotFound, "account not found: $id")
        } else {
            call.respondText(json.encodeToString(accounts.validate(bundle)), ContentType.Application.Json)
        }
    }

    get("/api/accounts/{id}/export") {
        if (!call.guard()) return@get
        val id = call.parameters["id"].orEmpty()
        val bytes = try {
            accounts.exportBundle(id)
        } catch (error: IllegalArgumentException) {
            call.respondError(HttpStatusCode.NotFound, error.message ?: "account not found: $id")
            return@get
        }
        call.response.header(HttpHeaders.ContentDisposition, "attachment; filename=\"$id.zip\"")
        call.respondBytes(bytes, ContentType.Application.Zip)
    }
}

/** OpenAPI descriptors for the account routes. */
internal val accountRouteDescriptors =
    listOf(
        ApiRouteDescriptor(
            method = "GET",
            path = "/api/accounts",
            summary = "List accounts",
            response = ListSerializer(Account.serializer()),
        ),
        ApiRouteDescriptor(
            method = "POST",
            path = "/api/accounts",
            summary = "Create account",
            request = AccountBundle.serializer(),
            response = AccountBundle.serializer(),
            successStatus = HttpStatusCode.Created,
            successDescription = "Created",
            errors =
                mapOf(
                    HttpStatusCode.BadRequest to "Bad Request",
                    HttpStatusCode.Conflict to "Account already exists",
                ),
        ),
        ApiRouteDescriptor(
            method = "POST",
            path = "/api/accounts/import",
            summary = "Import account bundle",
            requestBinary = true,
            response = AccountBundle.serializer(),
            successStatus = HttpStatusCode.Created,
            successDescription = "Created",
            queryParams = listOf(ApiQueryParam("force", "boolean")),
            errors = mapOf(HttpStatusCode.BadRequest to "Bad Request"),
        ),
        ApiRouteDescriptor(
            method = "GET",
            path = "/api/accounts/{id}",
            summary = "Get account bundle",
            response = AccountBundle.serializer(),
            errors = mapOf(HttpStatusCode.BadRequest to "Bad Request", HttpStatusCode.NotFound to "Not Found"),
        ),
        ApiRouteDescriptor(
            method = "PUT",
            path = "/api/accounts/{id}",
            summary = "Update account",
            request = AccountBundle.serializer(),
            response = AccountBundle.serializer(),
            errors = mapOf(HttpStatusCode.BadRequest to "Bad Request", HttpStatusCode.NotFound to "Not Found"),
        ),
        ApiRouteDescriptor(
            method = "DELETE",
            path = "/api/accounts/{id}",
            summary = "Delete account",
            successStatus = HttpStatusCode.NoContent,
            successDescription = "No Content",
            errors = mapOf(HttpStatusCode.BadRequest to "Bad Request", HttpStatusCode.NotFound to "Not Found"),
        ),
        ApiRouteDescriptor(
            method = "POST",
            path = "/api/accounts/{id}/validate",
            summary = "Validate account",
            response = AccountValidation.serializer(),
            errors = mapOf(HttpStatusCode.BadRequest to "Bad Request", HttpStatusCode.NotFound to "Not Found"),
        ),
        ApiRouteDescriptor(
            method = "GET",
            path = "/api/accounts/{id}/export",
            summary = "Export account bundle",
            responseKind = ApiResponseKind.BINARY,
            binaryMediaType = "application/zip",
            errors = mapOf(HttpStatusCode.NotFound to "Not Found"),
        ),
    )
