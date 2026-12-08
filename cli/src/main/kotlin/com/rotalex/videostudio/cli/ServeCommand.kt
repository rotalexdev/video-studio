package com.rotalex.videostudio.cli

import com.github.ajalt.clikt.core.CliktCommand
import com.github.ajalt.clikt.parameters.options.default
import com.github.ajalt.clikt.parameters.options.flag
import com.github.ajalt.clikt.parameters.options.option
import com.github.ajalt.clikt.parameters.types.int
import com.rotalex.videostudio.core.data.Workspace
import com.rotalex.videostudio.studio.server.StudioServer
import com.rotalex.videostudio.studio.server.generateStudioToken
import java.nio.file.Files

/**
 * `serve [--port] [--token] [--public]` — starts the studio server
 * (blocking) with a per-session auth token (§14.6): supplied via
 * `--token` or generated and printed once. `--public` binds all
 * interfaces (tunnel support lands in a later Phase 4 unit) and
 * always resolves a token.
 */
class ServeCommand : CliktCommand(name = "serve") {
    private val port by option("--port").int().default(StudioServer.DEFAULT_PORT)
    private val token by option("--token")
    private val public by option("--public").flag()

    override fun run() {
        val projectsDir = Workspace.detect().root.resolve("projects")
        val host = if (public) "0.0.0.0" else StudioServer.DEFAULT_HOST
        val generated = token == null
        val resolvedToken = token ?: generateStudioToken()
        echo("studio: http://$host:$port (projects: $projectsDir)")
        if (generated) {
            echo("studio token: $resolvedToken")
        }
        val assetsDir = findWebAssets(Workspace.detect().root)
        if (assetsDir != null) {
            echo("studio web: $assetsDir")
        }
        StudioServer(
            projectsDir = projectsDir,
            port = port,
            host = host,
            authToken = resolvedToken,
            assetsDir = assetsDir,
        ).start()
    }
}

/**
 * Locates the built web shell distribution (`index.html` under
 * `studio/web/build/dist`) when present; null in API-only mode.
 */
private fun findWebAssets(workspaceRoot: java.nio.file.Path): java.nio.file.Path? {
    val dist = workspaceRoot.resolve("studio/web/build/dist")
    if (!Files.isDirectory(dist)) return null
    return Files.walk(dist).use { stream ->
        stream
            .filter { Files.isRegularFile(it) && it.fileName.toString() == "index.html" }
            .findFirst()
            .orElse(null)
            ?.parent
    }
}
