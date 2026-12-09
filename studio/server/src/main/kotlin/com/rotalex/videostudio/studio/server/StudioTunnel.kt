package com.rotalex.videostudio.studio.server

import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** The persisted tunnel record (`jobs/tunnel.json`). */
@Serializable
data class TunnelInfo(
    val mode: String,
    val url: String? = null,
    val name: String? = null,
    val localPort: Int,
    val startedAtEpochMs: Long,
)

/** Handle to a running tunnel process. */
fun interface TunnelHandle {
    fun close()
}

/** Starts the tunnel process, feeding each output line to [onLine]. */
fun interface TunnelLauncher {
    fun launch(command: List<String>, onLine: (String) -> Unit): TunnelHandle
}

/** Production launcher: `cloudflared` as a child process with merged stdout/stderr. */
class ProcessTunnelLauncher : TunnelLauncher {
    override fun launch(command: List<String>, onLine: (String) -> Unit): TunnelHandle {
        val process = ProcessBuilder(command)
            .redirectErrorStream(true)
            .start()
        Thread {
            runCatching {
                process.inputStream.bufferedReader().forEachLine(onLine)
            }
        }.apply {
            isDaemon = true
            name = "studio-tunnel-output"
        }.start()
        return TunnelHandle { process.destroy() }
    }
}

private val QUICK_URL = Regex("""https://[A-Za-z0-9-]+\.trycloudflare\.com""")
private val NAMED_URL = Regex("""https://[^\s"']+""")

/**
 * Extracts the public URL from one cloudflared output line:
 * quick tunnels print a `trycloudflare.com` host; named tunnels
 * may print any `https` URL.
 */
fun parseTunnelUrl(line: String, mode: String): String? {
    val regex = if (mode == "named") NAMED_URL else QUICK_URL
    return regex.find(line)?.value?.trimEnd('/', '.', ')', ',')
}

/**
 * Owns the session tunnel lifecycle: launch `cloudflared`, wait
 * (bounded) for its public URL, record `jobs/tunnel.json`, and
 * destroy the process on [close]. Tests inject fake launchers, so
 * CI never needs the binary or the network.
 */
class CloudflareTunnel(
    private val launcher: TunnelLauncher,
    private val workspaceRoot: Path? = null,
    private val urlTimeoutMs: Long = 30_000,
) {
    private var handle: TunnelHandle? = null

    fun start(
        mode: String,
        port: Int,
        name: String? = null,
        onUrl: (String) -> Unit = {},
    ): TunnelInfo {
        require(mode == "quick" || mode == "named") { "unknown tunnel mode: $mode (expected quick or named)" }
        val command = if (mode == "named") {
            require(!name.isNullOrBlank()) { "named tunnel requires a tunnel name" }
            listOf("cloudflared", "tunnel", "run", name)
        } else {
            listOf(
                "cloudflared", "tunnel", "--url",
                "http://127.0.0.1:$port", "--no-autoupdate",
            )
        }
        val found = AtomicReference<String?>()
        val detected = CountDownLatch(1)
        handle = launcher.launch(command) { line ->
            if (found.get() == null) {
                parseTunnelUrl(line, mode)?.let { url ->
                    if (found.compareAndSet(null, url)) {
                        onUrl(url)
                        detected.countDown()
                    }
                }
            }
        }
        detected.await(urlTimeoutMs, TimeUnit.MILLISECONDS)
        val info = TunnelInfo(
            mode = mode,
            url = found.get(),
            name = if (mode == "named") name else null,
            localPort = port,
            startedAtEpochMs = System.currentTimeMillis(),
        )
        workspaceRoot?.let { writeRecord(it, info) }
        return info
    }

    fun close() {
        handle?.close()
        handle = null
    }

    private fun writeRecord(root: Path, info: TunnelInfo) {
        val jobsDir = root.resolve("jobs")
        Files.createDirectories(jobsDir)
        val json = Json { prettyPrint = true; encodeDefaults = true }
        Files.writeString(jobsDir.resolve("tunnel.json"), json.encodeToString(info) + "\n")
    }
}
