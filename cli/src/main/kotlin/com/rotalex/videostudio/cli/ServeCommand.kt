package com.rotalex.videostudio.cli

import com.github.ajalt.clikt.core.CliktCommand
import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.core.ProgramResult
import com.github.ajalt.clikt.parameters.options.default
import com.github.ajalt.clikt.parameters.options.flag
import com.github.ajalt.clikt.parameters.options.help
import com.github.ajalt.clikt.parameters.options.option
import com.github.ajalt.clikt.parameters.types.int
import com.github.ajalt.clikt.parameters.types.path
import com.rotalex.videostudio.core.data.Workspace
import com.rotalex.videostudio.studio.server.CloudflareTunnel
import com.rotalex.videostudio.studio.server.DEFAULT_MAX_QUEUED_JOBS
import com.rotalex.videostudio.studio.server.ProcessTunnelLauncher
import com.rotalex.videostudio.studio.server.RateLimitConfig
import com.rotalex.videostudio.studio.server.StudioServer
import com.rotalex.videostudio.studio.server.WebAppDelivery
import com.rotalex.videostudio.studio.server.generateStudioToken
import kotlinx.coroutines.runBlocking

/**
 * `serve [--port] [--token] [--public] [--concurrency] [--max-queued-jobs] [--rate-limit-ip] [--rate-limit-token] [--rate-limit-auth] [--trust-proxy] [--tunnel quick|named] [--tunnel-name <name>] [--web-assets <dir>]` — starts the studio server
 * (blocking) with a per-session auth token (§14.6): supplied via
 * `--token` or generated and printed once. `--public` binds all
 * interfaces; with `--tunnel` the server stays on loopback
 * behind cloudflared. The CLI always resolves a token. The webApp is ensured before serving:
 * a local developer build wins, then the per-version
 * cache, then a verified download from the matching GitHub
 * Release; without any bundle the API still runs and the root
 * answers JSON 404.
 */
open class ServeCommand(name: String = "serve") : CliktCommand(name = name) {
    override fun help(context: Context): String = "Serve the studio backend."

    private val port by option("--port").int().default(StudioServer.DEFAULT_PORT)
    private val token by option("--token")
    private val public by option("--public").flag()
    private val concurrency by option("--concurrency").int().default(1)
    private val maxQueuedJobs by option("--max-queued-jobs").int().default(DEFAULT_MAX_QUEUED_JOBS)
    private val rateLimitIp by option("--rate-limit-ip").int().default(RateLimitConfig().perIpPerMinute)
    private val rateLimitToken by option("--rate-limit-token").int().default(RateLimitConfig().perTokenPerMinute)
    private val rateLimitAuth by option("--rate-limit-auth").int().default(RateLimitConfig().failedAuthPerMinute)
    private val trustProxy by option("--trust-proxy").flag().help("Trust a proxy that overwrites X-Forwarded-For.")
    private val tunnel by option("--tunnel").help("Cloudflare tunnel mode: quick or named.")
    private val tunnelName by option("--tunnel-name").help("Name of the named Cloudflare tunnel.")
    private val webAssets by option("--web-assets").path().help("Web shell assets directory.")
    private val colab by option("--colab").flag()

    override fun run() {
        if (concurrency < 1) {
            echo("--concurrency must be >= 1: $concurrency")
            throw ProgramResult(5)
        }
        if (maxQueuedJobs < 1) {
            echo("--max-queued-jobs must be >= 1: $maxQueuedJobs")
            throw ProgramResult(5)
        }
        if (rateLimitIp < 1 || rateLimitToken < 1 || rateLimitAuth < 1) {
            echo(
                "--rate-limit-ip/--rate-limit-token/--rate-limit-auth must be >= 1: " +
                    "ip=$rateLimitIp token=$rateLimitToken auth=$rateLimitAuth",
            )
            throw ProgramResult(5)
        }
        if (tunnel != null && tunnel !in setOf("quick", "named")) {
            echo("--tunnel must be quick or named: $tunnel")
            throw ProgramResult(5)
        }
        if (tunnel == "named" && tunnelName.isNullOrBlank()) {
            echo("--tunnel named requires --tunnel-name")
            throw ProgramResult(5)
        }
        val workspaceRoot = Workspace.detect().root
        val projectsDir = workspaceRoot.resolve("projects")
        val host = if (tunnel != null) {
            StudioServer.DEFAULT_HOST
        } else if (public) {
            "0.0.0.0"
        } else {
            StudioServer.DEFAULT_HOST
        }
        val generated = token == null
        val resolvedToken = token ?: generateStudioToken()
        echo(
            "studio: http://$host:$port (projects: $projectsDir, " +
                "concurrency: $concurrency, max queued jobs: $maxQueuedJobs)",
        )
        echo(
            "studio rate limits per minute: ip=$rateLimitIp token=$rateLimitToken " +
                "failedAuth=$rateLimitAuth trustProxy=$trustProxy",
        )
        if (generated) {
            echo("studio token: $resolvedToken")
        }
        val localAssets = webAssets ?: StudioAssets.findAssets(workspaceRoot)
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
        val tunnelRunner = tunnel?.let { mode ->
            try {
                val runner = CloudflareTunnel(ProcessTunnelLauncher(), workspaceRoot)
                val info = runner.start(mode, port, tunnelName) { url ->
                    echo("studio tunnel: $url")
                    echo("warning: this URL is public; the studio token is required and rotates every session")
                }
                if (info.url == null) {
                    echo("studio tunnel: started without a detected URL (mode=$mode)")
                }
                Runtime.getRuntime().addShutdownHook(Thread { runner.close() })
                runner
            } catch (error: Exception) {
                echo("studio tunnel unavailable: ${error.message}")
                null
            }
        }
        try {
            StudioServer(
                workspaceRoot = workspaceRoot,
                port = port,
                host = host,
                authToken = resolvedToken,
                assetsDir = assetsDir,
                jobConcurrency = concurrency,
                colabEnabled = colab,
                maxQueuedJobs = maxQueuedJobs,
                rateLimit =
                    RateLimitConfig(
                        perIpPerMinute = rateLimitIp,
                        perTokenPerMinute = rateLimitToken,
                        failedAuthPerMinute = rateLimitAuth,
                        trustProxy = trustProxy,
                    ),
            ).start()
        } finally {
            tunnelRunner?.close()
        }
    }
}

/**
 * `studio serve` — same server as the top-level `serve` command,
 * grouped under `studio` per the §10.1 command tree.
 */
class StudioServeCommand : ServeCommand("serve") {
    override fun help(context: Context): String = "Serve the studio backend (studio group)."
}
