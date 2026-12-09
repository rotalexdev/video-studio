package com.rotalex.videostudio.webapp

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.window.ComposeViewport
import com.rotalex.videostudio.shared.StudioApiClient
import io.ktor.client.HttpClient
import io.ktor.client.engine.js.JS
import kotlinx.browser.document

fun main() {
    val client = StudioApiClient(
        baseUrl = "",
        tokenProvider = { null },
        client = HttpClient(JS),
    )
    ComposeViewport(document.body!!) {
        MaterialTheme {
            WebStudioApp(apiClient = client)
        }
    }
}
