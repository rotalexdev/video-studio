package com.rotalex.videostudio.desktop

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import com.rotalex.videostudio.core.engine.render.ThemeTokensLoader
import com.rotalex.videostudio.shared.StudioApiClient
import com.rotalex.videostudio.shared.StudioEditorShell
import com.rotalex.videostudio.shared.StudioEditorShellConfig
import com.rotalex.videostudio.shared.StudioTheme
import com.rotalex.videostudio.shared.StudioState
import com.rotalex.videostudio.shared.createStudioApiClient

/**
 * Desktop studio shell: the shared adaptive editor (see
 * StudioEditorShell) with theme tokens resolved from the bundled
 * token packs on disk instead of the API (the engine loader is
 * JVM-only, so it is injected as a lambda from here).
 */
@Composable
fun DesktopStudioApp(
    initialState: StudioState = StudioState(),
    loadOnStart: Boolean = true,
    apiClient: StudioApiClient? = null,
    baseUrl: String = defaultBaseUrl(),
    token: String? = defaultToken(),
) {
    val client =
        remember(apiClient, baseUrl, token) {
            apiClient ?: createStudioApiClient(baseUrl = baseUrl, tokenProvider = { token })
        }
    StudioTheme {
        StudioEditorShell(
            apiClient = client,
            config =
                StudioEditorShellConfig(
                    initialState = initialState,
                    loadOnStart = loadOnStart,
                    bundledAccounts = ThemeTokensLoader.bundledAccounts(),
                    localThemeRoles = { account ->
                        ThemeTokensLoader.paletteRoles(ThemeTokensLoader().loadBundled(account))
                    },
                ),
        )
    }
}

private const val DEFAULT_BASE_URL: String = "http://127.0.0.1:8080"

internal fun defaultBaseUrl(): String {
    val env = System.getenv("VIDEO_STUDIO_API_URL")?.takeIf { it.isNotBlank() }
    return env ?: DEFAULT_BASE_URL
}

internal fun defaultToken(): String? = System.getenv("VIDEO_STUDIO_TOKEN")?.takeIf { it.isNotBlank() }
