package com.rotalex.videostudio.cli

import com.github.ajalt.clikt.core.CliktCommand
import com.github.ajalt.clikt.parameters.options.default
import com.github.ajalt.clikt.parameters.options.option
import com.github.ajalt.clikt.parameters.types.int
import com.rotalex.videostudio.core.data.Workspace
import com.rotalex.videostudio.studio.server.StudioServer

/**
 * `serve [--port]` — starts the studio server on localhost
 * (blocking). Public/tunnel/token modes land in a later Phase 4
 * unit (§14.6).
 */
class ServeCommand : CliktCommand(name = "serve") {
    private val port by option("--port").int().default(StudioServer.DEFAULT_PORT)

    override fun run() {
        val projectsDir = Workspace.detect().root.resolve("projects")
        echo("studio: http://${StudioServer.DEFAULT_HOST}:$port (projects: $projectsDir)")
        StudioServer(projectsDir = projectsDir, port = port).start()
    }
}
