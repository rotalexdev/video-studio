package com.rotalex.videostudio.androidapp

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import com.rotalex.videostudio.shared.StudioEditorShell
import com.rotalex.videostudio.shared.createStudioApiClient

/**
 * Android studio shell: the shared adaptive editor (see
 * StudioEditorShell) on a client built from the resolved backend
 * coordinates. There is deliberately no default endpoint here so
 * release builds can never silently fall back to a development
 * address; resolution lives in MainActivity/StudioEndpointResolver.
 */
@Composable
fun AndroidStudioApp(
    baseUrl: String,
    token: String?,
) {
    val client =
        remember(baseUrl, token) {
            createStudioApiClient(baseUrl = baseUrl, tokenProvider = { token })
        }
    StudioEditorShell(apiClient = client)
}
