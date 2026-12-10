package com.rotalex.videostudio.webapp

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.unit.Density
import androidx.compose.ui.window.ComposeViewport
import com.rotalex.videostudio.shared.StudioApiClient
import io.ktor.client.HttpClient
import io.ktor.client.engine.js.Js
import kotlinx.browser.document
import kotlinx.browser.window

@OptIn(ExperimentalComposeUiApi::class)
fun main() {
    val client = StudioApiClient(
        baseUrl = "",
        tokenProvider = { window.localStorage.getItem("studio.token") },
        client = HttpClient(Js),
    )
    ComposeViewport(document.body!!) {
        CompositionLocalProvider(LocalDensity provides Density(1f)) {
            MaterialTheme {
                WebStudioApp(apiClient = client)
            }
        }
    }
}
