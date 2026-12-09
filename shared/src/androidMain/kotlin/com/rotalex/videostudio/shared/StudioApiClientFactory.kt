package com.rotalex.videostudio.shared

import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO

/**
 * Android factory: a CIO-backed [StudioApiClient] (CIO runs on
 * Android through `java.nio` channels, minSdk 26+).
 */
fun createStudioApiClient(
    baseUrl: String,
    tokenProvider: () -> String? = { null },
): StudioApiClient = StudioApiClient(
    baseUrl = baseUrl,
    tokenProvider = tokenProvider,
    client = HttpClient(CIO),
)
