package com.rotalex.videostudio.studio.server

import com.rotalex.videostudio.core.domain.Script
import com.rotalex.videostudio.core.domain.WordList
import com.rotalex.videostudio.core.engine.script.BibleLintService
import com.rotalex.videostudio.core.engine.script.LegacyScriptReader
import com.rotalex.videostudio.core.engine.script.ScriptWorkspaceContext
import com.rotalex.videostudio.core.engine.script.WordListLoader
import io.ktor.http.HttpStatusCode
import kotlinx.serialization.SerializationException
import java.io.IOException

/**
 * Shared validation and parsing helpers for the script API
 * (idea 47): strict named-script sets, threshold checks and the
 * bundled-word-list load, all answering as [ScriptApiException]
 * so handlers map them to one error body.
 */

internal class ScriptApiException(
    val status: HttpStatusCode,
    message: String,
    cause: Throwable? = null,
) : Exception(message, cause)

internal data class ParsedNamedScript(
    val name: String,
    val slug: String,
    val script: Script,
)

private val ACCOUNT_ID_PATTERN = Regex("[A-Za-z0-9][A-Za-z0-9_-]*")

internal fun readAccountIds(context: ScriptWorkspaceContext): List<String> =
    try {
        context.accountIds()
    } catch (error: SerializationException) {
        throw ScriptApiException(
            HttpStatusCode.InternalServerError,
            "could not read legacy cuentas.yml",
            error,
        )
    } catch (error: IOException) {
        throw ScriptApiException(
            HttpStatusCode.InternalServerError,
            "could not read legacy cuentas.yml",
            error,
        )
    }

internal fun parseScriptContent(
    content: String,
    field: String,
): Script =
    try {
        LegacyScriptReader().readText(content)
    } catch (error: SerializationException) {
        throw ScriptApiException(
            HttpStatusCode.BadRequest,
            "invalid script at $field: ${error.message ?: "unparseable script"}",
            error,
        )
    } catch (error: IllegalArgumentException) {
        throw ScriptApiException(
            HttpStatusCode.BadRequest,
            "invalid script at $field: ${error.message ?: "unparseable script"}",
            error,
        )
    }

internal fun parseNamedScript(
    input: NamedScriptInput,
    field: String,
    validateAccount: Boolean,
): ParsedNamedScript {
    val structuralError =
        when {
            input.name.isBlank() -> "$field.name must not be blank"
            input.name.contains('/') || input.name.contains('\\') || input.name.contains("..") ->
                "$field.name must be a plain file name"
            input.content.isBlank() -> "$field.content must not be blank"
            else -> null
        }
    if (structuralError != null) {
        throw ScriptApiException(HttpStatusCode.BadRequest, structuralError)
    }
    val script = parseScriptContent(input.content, field)
    if (validateAccount && !ACCOUNT_ID_PATTERN.matches(script.account)) {
        throw ScriptApiException(HttpStatusCode.BadRequest, "$field.account is not a valid account id")
    }
    return ParsedNamedScript(
        name = input.name,
        slug = BibleLintService.slugOf(input.name),
        script = script,
    )
}

internal fun parseNamedScripts(
    scripts: List<NamedScriptInput>,
    validateAccounts: Boolean,
): List<ParsedNamedScript> {
    val sizeError =
        when {
            scripts.isEmpty() -> "scripts must not be empty"
            scripts.size > MAX_SCRIPT_SET_ENTRIES ->
                "scripts exceeds the maximum of $MAX_SCRIPT_SET_ENTRIES entries"
            else -> null
        }
    if (sizeError != null) {
        throw ScriptApiException(HttpStatusCode.BadRequest, sizeError)
    }
    val seen = mutableSetOf<String>()
    return scripts.mapIndexed { index, input ->
        val parsed = parseNamedScript(input, "scripts[$index]", validateAccounts)
        if (!seen.add(parsed.name)) {
            throw ScriptApiException(HttpStatusCode.BadRequest, "duplicate script name: ${parsed.name}")
        }
        parsed
    }
}

internal fun validateThresholds(
    warning: Double,
    clash: Double,
) {
    val error =
        when {
            !warning.isFinite() || warning !in 0.0..1.0 ->
                "warningThreshold must be a finite number between 0 and 1"
            !clash.isFinite() || clash !in 0.0..1.0 ->
                "clashThreshold must be a finite number between 0 and 1"
            warning > clash -> "warningThreshold must not exceed clashThreshold"
            else -> null
        }
    if (error != null) {
        throw ScriptApiException(HttpStatusCode.BadRequest, error)
    }
}

internal fun bundledWordList(): WordList =
    try {
        WordListLoader().loadBundled()
    } catch (error: IllegalStateException) {
        throw ScriptApiException(HttpStatusCode.InternalServerError, "bundled word list unavailable", error)
    } catch (error: IOException) {
        throw ScriptApiException(HttpStatusCode.InternalServerError, "bundled word list unavailable", error)
    }
