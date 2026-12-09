package com.rotalex.videostudio.desktop

import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState

/**
 * Desktop entry point: `video-studio-desktop [--url=<api-url>] [--token=<token>]`.
 * Env vars `VIDEO_STUDIO_API_URL` / `VIDEO_STUDIO_TOKEN` act as defaults.
 */
fun main(args: Array<String>) {
    val url = args.firstOrNull { it.startsWith("--url=") }?.removePrefix("--url=")
    val token = args.firstOrNull { it.startsWith("--token=") }?.removePrefix("--token=")
    application {
        Window(
            onCloseRequest = ::exitApplication,
            title = "Video Studio",
            state = rememberWindowState(width = 1280.dp, height = 860.dp),
        ) {
            DesktopStudioApp(
                baseUrl = url ?: defaultBaseUrl(),
                token = token ?: defaultToken(),
            )
        }
    }
}
