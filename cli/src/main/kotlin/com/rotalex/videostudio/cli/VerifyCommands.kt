package com.rotalex.videostudio.cli

import com.github.ajalt.clikt.core.CliktCommand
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
import com.rotalex.videostudio.core.engine.verify.ClaimVerifier
import com.rotalex.videostudio.core.engine.verify.ProcessSearchProvider
import java.nio.file.Files
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** `verify` command group (legacy T12/T40/T41 home). */
class VerifyCommand : CliktCommand(name = "verify") {
    override fun run() = Unit
}

fun verifyCommand(): VerifyCommand = VerifyCommand().subcommands(VerifyClaimsCommand())

/**
 * `verify claims` (T12) — checks every numeric claim of the
 * official scripts (or one `--slug` / `--nuevo` file) against the
 * web and writes `reportes/verificacion-<slug>.json` per script.
 * `--gate` exits 1 when any claim has no source.
 */
class VerifyClaimsCommand : CliktCommand(name = "claims") {
    private val legacy by option("--legacy").path()
    private val slug by option("--slug")
    private val nuevo by option("--nuevo").path()
        .help("Verify one new script file instead of the matrix")
    private val maxClaims by option("--max").int().default(ClaimVerifier.DEFAULT_MAX_CLAIMS)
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
