package com.rotalex.videostudio.webapp

import androidx.compose.material3.MaterialTheme
import com.rotalex.videostudio.shared.StudioApiClient
import io.ktor.client.HttpClient
import io.ktor.client.engine.js.Js
import kotlinx.browser.window
import org.jetbrains.compose.web.window.CanvasBasedWindow

fun main() {
    val client = StudioApiClient(
        baseUrl = "",
        tokenProvider = { window.localStorage.getItem("studio.token") },
        client = HttpClient(Js),
    )
    CanvasBasedWindow(title = "Video Studio") {
        MaterialTheme {
            WebStudioApp(apiClient = client)
        }
    }
}
