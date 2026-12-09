package com.rotalex.videostudio.shared

import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO

/**
 * JVM/desktop factory: a CIO-backed [StudioApiClient]. Web and
 * Android hosts provide their platform engines instead.
 */
fun createStudioApiClient(
    baseUrl: String,
    tokenProvider: () -> String? = { null },
): StudioApiClient = StudioApiClient(
    baseUrl = baseUrl,
    tokenProvider = tokenProvider,
    client = HttpClient(CIO),
)
