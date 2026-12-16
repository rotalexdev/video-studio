package com.rotalex.videostudio.androidapp

/** Backend coordinates the app talks to. The token travels as the
 * `X-Studio-Token` header (see the shared API client), never in a URL. */
data class EndpointConfig(
    val baseUrl: String,
    val token: String?,
)

sealed interface EndpointResolution {
    data class Configured(val config: EndpointConfig) : EndpointResolution

    /** No endpoint is configured; the UI must say so instead of
     * silently connecting anywhere. */
    data object Missing : EndpointResolution
}

/** Emulator-host loopback, debug builds only: `10.0.2.2` reaches the
 * development host where `video-studio serve` runs. */
const val DEBUG_DEFAULT_BASE_URL: String = "http://10.0.2.2:8080"

/**
 * Pure resolution of backend coordinates, in precedence order:
 * stored configuration (in-app settings, token decrypted from secure
 * storage) always wins. Debug builds then fall back to the launch
 * intent extras (`api_url`/`token`, the historical adb workflow) and
 * finally to the emulator-host default. Release builds never consult
 * intent extras \u2014 they are world-writable input to an exported
 * activity \u2014 and without stored configuration the result is
 * [EndpointResolution.Missing], which the UI surfaces as a clear
 * "not configured" state instead of connecting to a nonexistent
 * emulator.
 */
object StudioEndpointResolver {

    fun resolve(
        isDebuggable: Boolean,
        storedBaseUrl: String?,
        storedToken: String?,
        intentBaseUrl: String?,
        intentToken: String?,
    ): EndpointResolution {
        val stored = storedBaseUrl?.trim()?.takeIf { it.isNotEmpty() }
        val fromIntent = intentBaseUrl?.trim()?.takeIf { it.isNotEmpty() }
        val baseUrl = stored
            ?: if (isDebuggable) {
                fromIntent ?: DEBUG_DEFAULT_BASE_URL
            } else {
                return EndpointResolution.Missing
            }
        val token = storedToken?.trim()?.takeIf { it.isNotEmpty() }
            ?: if (isDebuggable) {
                intentToken?.trim()?.takeIf { it.isNotEmpty() }
            } else {
                null
            }
        return EndpointResolution.Configured(
            EndpointConfig(baseUrl = baseUrl.trimEnd('/'), token = token),
        )
    }
}

/**
 * Outcome of validating the endpoint configuration form: either the
 * normalized coordinates ready to persist, or the exact message the
 * screen shows. Extracted from the composable so the JVM tests pin
 * the same rules the UI enforces.
 */
internal sealed interface EndpointInputValidation {
    data class Valid(
        val baseUrl: String,
        val token: String?,
    ) : EndpointInputValidation

    data class Invalid(
        val message: String,
    ) : EndpointInputValidation
}

internal fun validateEndpointInput(
    baseUrl: String,
    token: String,
): EndpointInputValidation {
    val trimmed = baseUrl.trim()
    return when {
        trimmed.isEmpty() ->
            EndpointInputValidation.Invalid("Enter the studio URL first.")
        !trimmed.startsWith("http://") && !trimmed.startsWith("https://") ->
            EndpointInputValidation.Invalid("The studio URL must start with http:// or https://.")
        else ->
            EndpointInputValidation.Valid(
                baseUrl = trimmed.trimEnd('/'),
                token = token.trim().takeIf { it.isNotEmpty() },
            )
    }
}

/**
 * Whether launch intent extras should be migrated into stored
 * configuration: debuggable builds only, only when resolution came
 * from the extras themselves (nothing stored yet) and at least one
 * extra was actually supplied.
 */
internal fun shouldPersistIntentEndpoint(
    isDebuggable: Boolean,
    resolution: EndpointResolution,
    storedBaseUrl: String?,
    intentUrl: String?,
    intentToken: String?,
): Boolean =
    isDebuggable &&
        resolution is EndpointResolution.Configured &&
        storedBaseUrl == null &&
        (!intentUrl.isNullOrBlank() || !intentToken.isNullOrBlank())
