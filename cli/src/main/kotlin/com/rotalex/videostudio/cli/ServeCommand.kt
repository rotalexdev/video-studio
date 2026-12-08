package com.rotalex.videostudio.cli

import com.github.ajalt.clikt.core.CliktCommand
import com.github.ajalt.clikt.parameters.options.default
import com.github.ajalt.clikt.parameters.options.flag
import com.github.ajalt.clikt.parameters.options.option
import com.github.ajalt.clikt.parameters.types.int
import com.rotalex.videostudio.core.data.Workspace
import com.rotalex.videostudio.studio.server.StudioServer
import com.rotalex.videostudio.studio.server.generateStudioToken

/**
 * `serve [--port] [--token] [--public]` — starts the studio server
 * (blocking) with a per-session auth token (§14.6): supplied via
 * `--token` or generated and printed once. `--public` binds all
 * interfaces (tunnel support lands in a later Phase 4 unit) and
 * always resolves a token. When a web distribution was built
 * (`studio build`), its assets directory is served at the root and
 * under the assets subtree.
 */
open class ServeCommand(name: String = "serve") : CliktCommand(name = name) {
    private val port by option("--port").int().default(StudioServer.DEFAULT_PORT)
    private val token by option("--token")
    private val public by option("--public").flag()

    override fun run() {
        val workspaceRoot = Workspace.detect().root
        val projectsDir = workspaceRoot.resolve("projects")
        val host = if (public) "0.0.0.0" else StudioServer.DEFAULT_HOST
        val generated = token == null
        val resolvedToken = token ?: generateStudioToken()
        echo("studio: http://$host:$port (projects: $projectsDir)")
        if (generated) {
            echo("studio token: $resolvedToken")
        }
        val assetsDir = StudioBuild.findAssets(workspaceRoot)
        if (assetsDir != null) {
            echo("studio web: $assetsDir")
        }
        StudioServer(
            workspaceRoot = workspaceRoot,
            port = port,
            host = host,
            authToken = resolvedToken,
            assetsDir = assetsDir,
        ).start()
    }
}

/**
 * `studio serve` — same server as the top-level `serve` command,
 * grouped under `studio` per the §10.1 command tree.
 */
class StudioServeCommand : ServeCommand("serve")
