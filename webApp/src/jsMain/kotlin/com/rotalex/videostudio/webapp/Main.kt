package com.rotalex.videostudio.webapp

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.window.ComposeViewport
import com.rotalex.videostudio.shared.StudioApiClient
import io.ktor.client.HttpClient
import io.ktor.client.engine.js.Js
import kotlinx.browser.window

@OptIn(ExperimentalComposeUiApi::class)
fun main() {
    val client =
        StudioApiClient(
            baseUrl = "",
            tokenProvider = { window.localStorage.getItem("studio.token") },
            client = HttpClient(Js),
        )
    ComposeViewport(
        viewportContainerId = "composeApplication",
        configure = { isA11YEnabled = true },
    ) {
        MaterialTheme {
            WebStudioApp(apiClient = client)
        }
    }
}
