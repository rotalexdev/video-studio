package com.rotalex.videostudio.cli

import com.github.ajalt.clikt.core.CliktCommand
import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.core.ProgramResult
import com.github.ajalt.clikt.core.subcommands
import com.github.ajalt.clikt.parameters.options.default
import com.github.ajalt.clikt.parameters.options.flag
import com.github.ajalt.clikt.parameters.options.help
import com.github.ajalt.clikt.parameters.options.option
import com.github.ajalt.clikt.parameters.types.int
import com.github.ajalt.clikt.parameters.types.path
import com.rotalex.videostudio.core.data.Workspace
import com.rotalex.videostudio.core.domain.ClaimScriptReport
import com.rotalex.videostudio.core.engine.script.BibleLintService
import com.rotalex.videostudio.core.engine.script.LegacyScriptReader
import com.rotalex.videostudio.core.engine.bio.BioPageGenerator
import com.rotalex.videostudio.core.engine.livesources.HandleChecker
import com.rotalex.videostudio.core.engine.livesources.JdkHttpFetcher
import com.rotalex.videostudio.core.engine.livesources.LiveSourceChecker
import com.rotalex.videostudio.core.engine.verify.ClaimVerifier
import com.rotalex.videostudio.core.engine.verify.ProcessSearchProvider
import java.nio.file.Files
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** `verify` command group (legacy T12/T40/T41 home). */
class VerifyCommand : CliktCommand(name = "verify") {
    override fun help(context: Context): String = "Verify claims, sources and handles."

    override fun run() = Unit
}

fun verifyCommand(): VerifyCommand =
    VerifyCommand().subcommands(
        VerifyClaimsCommand(),
        VerifySourcesCommand(),
        VerifyHandlesCommand(),
    )

/**
 * `verify claims` (T12) — checks every numeric claim of the
 * official scripts (or one `--slug` / `--nuevo` file) against the
 * web and writes `reportes/verificacion-<slug>.json` per script.
 * `--gate` exits 1 when any claim has no source.
 */
class VerifyClaimsCommand : CliktCommand(name = "claims") {
    override fun help(context: Context): String = "Corroborate numeric claims against web sources (T12)."

    private val legacy by option("--legacy").path()
    private val slug by option("--slug")
    private val nuevo by option("--nuevo").path()
        .help("Verify one new script file instead of the matrix")
    private val maxClaims by option("--max")
        .int()
        .default(ClaimVerifier.DEFAULT_MAX_CLAIMS)
        .help("Maximum number of claims to verify.")
    private val gate by option("--gate").flag()
    private val json by option("--json").flag()

    override fun run() {
        val payload = legacy ?: Workspace.detect().root
        val fabrica = payload.resolve("fabrica-guiones")
        val reader = LegacyScriptReader()
        val verifier = ClaimVerifier(ProcessSearchProvider())

        val objectives: List<Pair<String, com.rotalex.videostudio.core.domain.Script>> = if (nuevo != null) {
            val file = nuevo!!
            if (!Files.isRegularFile(file)) {
                echo("Script not found: $file")
                throw ProgramResult(5)
            }
            val script = try {
                reader.read(file)
            } catch (error: IllegalArgumentException) {
                echo(error.message)
                throw ProgramResult(5)
            }
            val stem = file.fileName.toString()
                .removeSuffix(".yaml").removeSuffix(".yml")
                .removePrefix("guion-")
            listOf("NUEVO-$stem" to script)
        } else {
            val guionesDir = fabrica.resolve("guiones")
            if (!Files.isDirectory(guionesDir)) {
                echo("Scripts directory not found: $guionesDir")
                throw ProgramResult(5)
            }
            val files = Files.list(guionesDir).use { stream ->
                stream
                    .filter { Files.isRegularFile(it) }
                    .filter { it.fileName.toString().startsWith("guion") && it.fileName.toString().endsWith(".yaml") }
                    .sorted()
                    .toList()
            }
            val all = files.mapNotNull { file ->
                val script = runCatching { reader.read(file) }.getOrNull() ?: return@mapNotNull null
                BibleLintService.slugOf(file.fileName.toString()) to script
            }
            if (slug != null) {
                val selected = all.filter { it.first == slug }
                if (selected.isEmpty()) {
                    echo("[error] unknown slug: $slug")
                    throw ProgramResult(5)
                }
                selected
            } else {
                all
            }
        }

        val reportesDir = fabrica.resolve("reportes")
        Files.createDirectories(reportesDir)
        var noSourceTotal = 0
        val reports = mutableListOf<ClaimScriptReport>()

        for ((scriptSlug, script) in objectives) {
            val claims = verifier.verifyScript(script, maxClaims)
            noSourceTotal += claims.count { it.state == "NO_SOURCE" }
            val report = ClaimScriptReport(slug = scriptSlug, claims = claims)
            reports += report
            val outJson = reportesDir.resolve("verificacion-$scriptSlug.json")
            Files.writeString(
                outJson,
                Json { prettyPrint = true; encodeDefaults = true }.encodeToString(report) + "\n",
            )
            if (!json) {
                echo("== $scriptSlug: ${claims.size} claims ==")
                for (claim in claims) {
                    val sourceHint = if (claim.sources.isNotEmpty()) {
                        " [${claim.sources.size} source(s)]"
                    } else {
                        ""
                    }
                    echo(
                        "  ${claim.state.padEnd(10)} beat ${claim.beat.padEnd(12)} " +
                            "nums=${claim.nums.joinToString(",").ifEmpty { "-" }}$sourceHint",
                    )
                }
                echo("[ok] $outJson")
            }
        }

        if (json) {
            echo(
                Json { prettyPrint = true; encodeDefaults = true }
                    .encodeToString(reports),
            )
        } else {
            echo()
            echo("Total NO SOURCE: $noSourceTotal")
        }

        if (gate && noSourceTotal > 0) {
            echo("[gate] claims without source")
            throw ProgramResult(1)
        }
        if (gate) {
            echo("[gate] OK")
        }
    }
}

/**
 * `verify sources` (T40) — liveness probe of every URL cited by
 * the claim verification reports. Dead sources fail `V1` (their
 * claims demote to doubtful on re-verification); anti-bot and
 * network failures warn `V2`. `--gate` exits 1 on dead sources.
 */
class VerifySourcesCommand : CliktCommand(name = "sources") {
    override fun help(context: Context): String = "Live-source link-rot probe over verification reports (T40)."

    private val legacy by option("--legacy").path()
    private val gate by option("--gate").flag()
    private val timeout by option("--timeout").int().default(LiveSourceChecker.DEFAULT_TIMEOUT_SECONDS)
    private val json by option("--json").flag()

    override fun run() {
        val payload = legacy ?: Workspace.detect().root
        val reportesDir = payload.resolve("fabrica-guiones").resolve("reportes")
        val checker = LiveSourceChecker(JdkHttpFetcher(ranged = true), timeout)
        val files = if (Files.isDirectory(reportesDir)) {
            Files.list(reportesDir).use { stream ->
                stream
                    .filter { Files.isRegularFile(it) && it.fileName.toString().startsWith("verificacion-") }
                    .sorted()
                    .toList()
            }
        } else {
            emptyList()
        }
        val report = checker.check(checker.collectUrls(files))
        val fails = report.findings.count { it.severity == "FAIL" }

        if (json) {
            echo(Json { prettyPrint = true; encodeDefaults = true }.encodeToString(report))
        } else {
            echo("# fuentes_vivas (T40) — live sources")
            echo()
            echo(
                "URLs checked: ${report.checkedUrls} · alive: ${report.alive} · " +
                    "dead: ${report.dead} · inconclusive/no-network: ${report.inconclusive} · " +
                    "FAIL: $fails",
            )
            echo()
            for (result in report.results) {
                echo("- [${result.kind}] ${result.url.take(95)} (${result.detail})")
            }
            if (report.findings.isNotEmpty()) {
                echo()
                for (finding in report.findings) {
                    echo("- [${finding.severity}] ${finding.rule}: ${finding.detail}")
                }
            }
        }

        if (gate) {
            if (fails > 0) {
                echo()
                echo("GATE fuentes_vivas: $fails FAIL")
                throw ProgramResult(1)
            }
            echo()
            echo("GATE fuentes_vivas: OK (${report.findings.size} warnings)")
        }
    }
}

/**
 * `verify handles` (T41) — probes every planned bio handle on
 * TikTok/Instagram/YouTube and classifies conservatively with HTTP
 * evidence. `--gate` fails only on missing handles (`H1`).
 */
class VerifyHandlesCommand : CliktCommand(name = "handles") {
    override fun help(context: Context): String = "Planned-handle availability probe per platform (T41)."

    private val legacy by option("--legacy").path()
    private val gate by option("--gate").flag()
    private val timeout by option("--timeout").int().default(HandleChecker.DEFAULT_TIMEOUT_SECONDS)
    private val json by option("--json").flag()

    override fun run() {
        val payload = legacy ?: Workspace.detect().root
        val bios = try {
            BioPageGenerator().readLegacyBios(payload)
        } catch (error: Exception) {
            echo("Could not read legacy cuentas.yml: ${error.message}")
            throw ProgramResult(5)
        } ?: emptyMap()
        val handles = bios.mapValues { (_, block) -> block.handle ?: "" }

        val report = HandleChecker(JdkHttpFetcher(), timeout).check(handles)
        val fails = report.findings.count { it.severity == "FAIL" }

        if (json) {
            echo(Json { prettyPrint = true; encodeDefaults = true }.encodeToString(report))
        } else {
            for (result in report.results) {
                echo(
                    "  ${result.account.padEnd(18)} ${result.platform.padEnd(10)} " +
                        "${result.state.padEnd(16)} ${result.evidence.take(60)}",
                )
            }
            echo()
            echo(
                "Handles: ${report.accounts} · queries: ${report.queries} · " +
                    "taken: ${report.taken} · free: ${report.free} · inconclusive: ${report.inconclusive}",
            )
            if (report.findings.isNotEmpty()) {
                echo()
                for (finding in report.findings) {
                    echo("- [${finding.severity}] ${finding.rule}: ${finding.detail}")
                }
            }
        }

        if (gate) {
            if (fails > 0) {
                echo()
                echo("GATE handles: $fails FAIL")
                throw ProgramResult(1)
            }
            echo()
            echo("GATE handles: OK (${report.findings.size} warnings)")
        }
    }
}
