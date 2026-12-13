package com.rotalex.videostudio.webapp

import androidx.compose.runtime.Composable
import com.rotalex.videostudio.shared.StudioApiClient
import com.rotalex.videostudio.shared.StudioEditorShell

/**
 * Browser studio shell: the shared adaptive editor (see
 * StudioEditorShell) on the platform-injected API client
 * (same-origin by default).
 */
@Composable
fun WebStudioApp(apiClient: StudioApiClient) {
    StudioEditorShell(apiClient = apiClient)
}
