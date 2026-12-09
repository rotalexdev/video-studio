package com.rotalex.videostudio.cli

import com.github.ajalt.clikt.core.CliktCommand
import com.github.ajalt.clikt.core.ProgramResult
import com.github.ajalt.clikt.parameters.options.default
import com.github.ajalt.clikt.parameters.options.flag
import com.github.ajalt.clikt.parameters.options.option
import com.github.ajalt.clikt.parameters.types.int
import com.rotalex.videostudio.core.data.Workspace
import com.rotalex.videostudio.studio.server.StudioServer
import com.rotalex.videostudio.studio.server.WebAppDelivery
import com.rotalex.videostudio.studio.server.generateStudioToken
import kotlinx.coroutines.runBlocking

/**
 * `serve [--port] [--token] [--public] [--concurrency]` — starts the studio server
 * (blocking) with a per-session auth token (§14.6): supplied via
 * `--token` or generated and printed once. `--public` binds all
 * interfaces (tunnel support lands in a later Phase 4 unit) and
 * always resolves a token. The webApp is ensured before serving:
 * a local developer build wins, then the per-version
 * cache, then a verified download from the matching GitHub
 * Release; without any bundle the API still runs and the root
 * answers JSON 404.
 */
open class ServeCommand(name: String = "serve") : CliktCommand(name = name) {
    private val port by option("--port").int().default(StudioServer.DEFAULT_PORT)
    private val token by option("--token")
    private val public by option("--public").flag()
    private val concurrency by option("--concurrency").int().default(1)

    override fun run() {
        if (concurrency < 1) {
            echo("--concurrency must be >= 1: $concurrency")
            throw ProgramResult(5)
        }
        val workspaceRoot = Workspace.detect().root
        val projectsDir = workspaceRoot.resolve("projects")
        val host = if (public) "0.0.0.0" else StudioServer.DEFAULT_HOST
        val generated = token == null
        val resolvedToken = token ?: generateStudioToken()
        echo("studio: http://$host:$port (projects: $projectsDir, concurrency: $concurrency)")
        if (generated) {
            echo("studio token: $resolvedToken")
        }
        val localAssets = StudioAssets.findAssets(workspaceRoot)
        val assetsDir = try {
            runBlocking {
                WebAppDelivery.create(AppVersion.VERSION).ensureInstalled(localAssets)
            }
        } catch (error: Exception) {
            echo("studio web unavailable: ${error.message}")
            null
        }
        if (assetsDir != null) {
            echo("studio web: $assetsDir")
        }
        StudioServer(
            workspaceRoot = workspaceRoot,
            port = port,
            host = host,
            authToken = resolvedToken,
            assetsDir = assetsDir,
            jobConcurrency = concurrency,
        ).start()
    }
}

/**
 * `studio serve` — same server as the top-level `serve` command,
 * grouped under `studio` per the §10.1 command tree.
 */
class StudioServeCommand : ServeCommand("serve")
