package com.rotalex.videostudio.studio.server

import com.rotalex.videostudio.core.accounts.FileAccountStore
import com.rotalex.videostudio.core.domain.AbReport
import com.rotalex.videostudio.core.domain.AdaptationReport
import com.rotalex.videostudio.core.domain.CollisionReport
import com.rotalex.videostudio.core.domain.ScriptValidation
import com.rotalex.videostudio.core.domain.WordLintReport
import com.rotalex.videostudio.core.domain.ports.AccountStore
import com.rotalex.videostudio.core.engine.ab.AbHookPlanner
import com.rotalex.videostudio.core.engine.ab.HookScriptInput
import com.rotalex.videostudio.core.engine.adapt.AccountAdapter
import com.rotalex.videostudio.core.engine.collision.CollisionChecker
import com.rotalex.videostudio.core.engine.collision.CollisionScriptInput
import com.rotalex.videostudio.core.engine.script.ScriptValidator
import com.rotalex.videostudio.core.engine.script.ScriptWorkspaceContext
import com.rotalex.videostudio.core.engine.script.WordFilter
import com.rotalex.videostudio.core.engine.vault.VaultBuilder
import com.rotalex.videostudio.core.engine.vault.VaultScriptInput
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.application.call
import io.ktor.server.response.respondText
import io.ktor.server.routing.Route
import io.ktor.server.routing.post
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.nio.file.Path

/** Maximum number of scripts accepted in one script-set request. */
const val MAX_SCRIPT_SET_ENTRIES: Int = 200

internal val strictScriptJson =
    Json {
        ignoreUnknownKeys = false
        encodeDefaults = true
    }

/**
 * The `POST /api/scripts/validate` body: the script YAML content
 * plus an optional display name (never used as a path).
 */
@Serializable
data class ScriptValidateRequest(
    val content: String,
    val name: String? = null,
)

/** One named script content inside a script-set request body. */
@Serializable
data class NamedScriptInput(
    val name: String,
    val content: String,
)

/** The `POST /api/scripts/{lint,ab,adapt}` body: a named script set. */
@Serializable
data class ScriptSetRequest(
    val scripts: List<NamedScriptInput>,
)

/**
 * The `POST /api/scripts/collision` body: the corpus, an optional
 * new script to compare against it, and optional thresholds
 * (CLI defaults when omitted).
 */
@Serializable
data class ScriptCollisionRequest(
    val scripts: List<NamedScriptInput>,
    val nuevo: NamedScriptInput? = null,
    val warningThreshold: Double? = null,
    val clashThreshold: Double? = null,
)

/**
 * Script API (idea 47): stateless content-in endpoints mirroring
 * the CLI `script` commands. Validation failures are data (200
 * with the CLI `--json` report); only malformed input answers
 * 400. Nothing here writes to the workspace: `ab` variants,
 * adapted drafts and the collision report stay CLI-only writes,
 * and captions lint is not mirrored (it needs a directory).
 * `ab`/`adapt` read bibles, accounts and the vault manual from
 * the server workspace through [ScriptWorkspaceContext] and
 * register only when a workspace root is configured.
 */
fun Route.studioScriptRoutes(
    workspaceRoot: Path?,
    accountStore: AccountStore?,
    authToken: String?,
    json: Json,
) {
    val context =
        workspaceRoot?.let { root ->
            ScriptWorkspaceContext(root, accountStore ?: FileAccountStore(root))
        }
    validateScriptRoute(authToken, json)
    lintScriptRoute(authToken, json)
    collisionScriptRoute(authToken, json)
    if (context != null) {
        abScriptRoute(context, authToken, json)
        adaptScriptRoute(context, authToken, json)
    }
}

@Suppress("RedundantSuspendModifier") // respondText is suspend; same precedent as decideStudioRateLimit
internal suspend fun ApplicationCall.respondScriptError(
    json: Json,
    error: Exception,
) {
    val (status, message) =
        when (error) {
            is ScriptApiException -> error.status to error.message.orEmpty()
            is SerializationException -> HttpStatusCode.BadRequest to "malformed request: ${error.message}"
            else -> HttpStatusCode.InternalServerError to "script request failed"
        }
    respondText(
        json.encodeToString(ApiError(message)),
        ContentType.Application.Json,
        status,
    )
}

@Suppress("UnreachableCode") // detekt false positive after checkStudioToken in routing lambdas
private fun Route.validateScriptRoute(
    authToken: String?,
    json: Json,
) {
    post("/api/scripts/validate") {
        if (!call.checkStudioToken(authToken, json)) return@post
        try {
            val bodyText = call.receiveTextLimited(MAX_JSON_BODY_BYTES) ?: return@post
            val request = strictScriptJson.decodeFromString<ScriptValidateRequest>(bodyText)
            if (request.content.isBlank()) {
                throw ScriptApiException(HttpStatusCode.BadRequest, "content must not be blank")
            }
            val script = parseScriptContent(request.content, "content")
            val report = ScriptValidator().validate(script)
            call.respondText(json.encodeToString(report), ContentType.Application.Json)
        } catch (error: ScriptApiException) {
            call.respondScriptError(json, error)
        } catch (error: SerializationException) {
            call.respondScriptError(json, error)
        }
    }
}

@Suppress("UnreachableCode") // detekt false positive after checkStudioToken in routing lambdas
private fun Route.lintScriptRoute(
    authToken: String?,
    json: Json,
) {
    post("/api/scripts/lint") {
        if (!call.checkStudioToken(authToken, json)) return@post
        try {
            val bodyText = call.receiveTextLimited(MAX_JSON_BODY_BYTES) ?: return@post
            val request = strictScriptJson.decodeFromString<ScriptSetRequest>(bodyText)
            val parsed = parseNamedScripts(request.scripts, validateAccounts = false)
            val wordList = bundledWordList()
            val findings = parsed.flatMap { WordFilter(wordList).scanScript(it.slug, it.script) }
            val report = WordLintReport(findings, wordList.entries.size)
            call.respondText(json.encodeToString(report), ContentType.Application.Json)
        } catch (error: ScriptApiException) {
            call.respondScriptError(json, error)
        } catch (error: SerializationException) {
            call.respondScriptError(json, error)
        }
    }
}

@Suppress("UnreachableCode") // detekt false positive after checkStudioToken in routing lambdas
private fun Route.collisionScriptRoute(
    authToken: String?,
    json: Json,
) {
    post("/api/scripts/collision") {
        if (!call.checkStudioToken(authToken, json)) return@post
        try {
            val bodyText = call.receiveTextLimited(MAX_JSON_BODY_BYTES) ?: return@post
            val request = strictScriptJson.decodeFromString<ScriptCollisionRequest>(bodyText)
            val warning = request.warningThreshold ?: CollisionChecker.DEFAULT_WARNING_THRESHOLD
            val clash = request.clashThreshold ?: CollisionChecker.DEFAULT_CLASH_THRESHOLD
            validateThresholds(warning, clash)
            val parsed = parseNamedScripts(request.scripts, validateAccounts = false)
            val corpus = parsed.map { CollisionScriptInput(it.slug, it.script.account, it.script) }.toMutableList()
            request.nuevo?.let { nuevo ->
                val parsedNuevo = parseNamedScript(nuevo, "nuevo", validateAccount = false)
                val stem = nuevo.name.removeSuffix(".yaml").removeSuffix(".yml")
                corpus +=
                    CollisionScriptInput(
                        slug = stem.replace("guion-", "NUEVO-"),
                        account = parsedNuevo.script.account,
                        script = parsedNuevo.script,
                    )
            }
            val report = CollisionChecker().check(corpus, warning, clash)
            call.respondText(json.encodeToString(report), ContentType.Application.Json)
        } catch (error: ScriptApiException) {
            call.respondScriptError(json, error)
        } catch (error: SerializationException) {
            call.respondScriptError(json, error)
        }
    }
}

@Suppress("UnreachableCode") // detekt false positive after checkStudioToken in routing lambdas
private fun Route.abScriptRoute(
    context: ScriptWorkspaceContext,
    authToken: String?,
    json: Json,
) {
    post("/api/scripts/ab") {
        if (!call.checkStudioToken(authToken, json)) return@post
        try {
            val bodyText = call.receiveTextLimited(MAX_JSON_BODY_BYTES) ?: return@post
            val request = strictScriptJson.decodeFromString<ScriptSetRequest>(bodyText)
            val parsed = parseNamedScripts(request.scripts, validateAccounts = true)
            val inputs =
                parsed.map {
                    HookScriptInput(
                        slug = it.slug,
                        account = it.script.account,
                        fileName = it.name,
                        script = it.script,
                    )
                }
            val report = AbHookPlanner(bundledWordList()).report(inputs, context::bibleOf)
            call.respondText(json.encodeToString(report), ContentType.Application.Json)
        } catch (error: ScriptApiException) {
            call.respondScriptError(json, error)
        } catch (error: SerializationException) {
            call.respondScriptError(json, error)
        }
    }
}

@Suppress("UnreachableCode") // detekt false positive after checkStudioToken in routing lambdas
private fun Route.adaptScriptRoute(
    context: ScriptWorkspaceContext,
    authToken: String?,
    json: Json,
) {
    post("/api/scripts/adapt") {
        if (!call.checkStudioToken(authToken, json)) return@post
        try {
            val bodyText = call.receiveTextLimited(MAX_JSON_BODY_BYTES) ?: return@post
            val request = strictScriptJson.decodeFromString<ScriptSetRequest>(bodyText)
            val parsed = parseNamedScripts(request.scripts, validateAccounts = true)
            val inputs =
                parsed.map {
                    HookScriptInput(
                        slug = it.slug,
                        account = it.script.account,
                        fileName = it.name,
                        script = it.script,
                    )
                }
            val accounts = readAccountIds(context)
            val (vaultItems, _) =
                VaultBuilder().build(
                    inputs.map { VaultScriptInput(it.slug, it.account, it.script) },
                    context.vaultManualText(),
                )
            val adapter = AccountAdapter(bundledWordList())
            val feasibility = adapter.feasibility(inputs, accounts, vaultItems, context::bibleOf)
            val report = adapter.report(feasibility, emptyList(), emptyList())
            call.respondText(json.encodeToString(report), ContentType.Application.Json)
        } catch (error: ScriptApiException) {
            call.respondScriptError(json, error)
        } catch (error: SerializationException) {
            call.respondScriptError(json, error)
        }
    }
}

/**
 * OpenAPI descriptors for the script routes: validate/lint/
 * collision always, `ab`/`adapt` only with a workspace root
 * (mirrors the registration condition).
 */
internal fun scriptRouteDescriptors(includeWorkspace: Boolean): List<ApiRouteDescriptor> {
    val always =
        listOf(
            ApiRouteDescriptor(
                method = "POST",
                path = "/api/scripts/validate",
                summary = "Validate script content",
                request = ScriptValidateRequest.serializer(),
                response = ScriptValidation.serializer(),
                errors = mapOf(HttpStatusCode.BadRequest to "Bad Request"),
            ),
            ApiRouteDescriptor(
                method = "POST",
                path = "/api/scripts/lint",
                summary = "Lint named script contents",
                request = ScriptSetRequest.serializer(),
                response = WordLintReport.serializer(),
                errors = mapOf(HttpStatusCode.BadRequest to "Bad Request"),
            ),
            ApiRouteDescriptor(
                method = "POST",
                path = "/api/scripts/collision",
                summary = "Pairwise topic collisions",
                request = ScriptCollisionRequest.serializer(),
                response = CollisionReport.serializer(),
                errors = mapOf(HttpStatusCode.BadRequest to "Bad Request"),
            ),
        )
    if (!includeWorkspace) return always
    return always +
        listOf(
            ApiRouteDescriptor(
                method = "POST",
                path = "/api/scripts/ab",
                summary = "Propose A/B hook variants",
                request = ScriptSetRequest.serializer(),
                response = AbReport.serializer(),
                errors = mapOf(HttpStatusCode.BadRequest to "Bad Request"),
            ),
            ApiRouteDescriptor(
                method = "POST",
                path = "/api/scripts/adapt",
                summary = "Cross-account feasibility matrix",
                request = ScriptSetRequest.serializer(),
                response = AdaptationReport.serializer(),
                errors = mapOf(HttpStatusCode.BadRequest to "Bad Request"),
            ),
        )
}
