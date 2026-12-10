package com.rotalex.videostudio.webapp

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.window.ComposeViewport
import com.rotalex.videostudio.shared.StudioApiClient
import io.ktor.client.HttpClient
import io.ktor.client.engine.js.Js
import kotlinx.browser.document

@OptIn(ExperimentalComposeUiApi::class)
fun main() {
    val client = StudioApiClient(
        baseUrl = "",
        tokenProvider = { null },
        client = HttpClient(Js),
    )
    ComposeViewport(document.body!!, configure = { isA11YEnabled = true }) {
        MaterialTheme {
            WebStudioApp(apiClient = client)
        }
    }
}
