package com.rotalex.videostudio.cli

import com.github.ajalt.clikt.core.CliktCommand
import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.core.ProgramResult
import com.github.ajalt.clikt.parameters.options.flag
import com.github.ajalt.clikt.parameters.options.option
import com.github.ajalt.clikt.parameters.types.path
import com.rotalex.videostudio.core.accounts.FileAccountStore
import com.rotalex.videostudio.core.data.Workspace
import com.rotalex.videostudio.core.domain.BioFinding
import com.rotalex.videostudio.core.domain.BioReport
import com.rotalex.videostudio.core.engine.bio.BioAccountInput
import com.rotalex.videostudio.core.engine.bio.BioCrossLink
import com.rotalex.videostudio.core.engine.bio.BioPageGenerator
import com.rotalex.videostudio.core.engine.identity.IdentityChecker
import com.rotalex.videostudio.core.engine.manifest.ManifestIndex
import com.rotalex.videostudio.core.engine.script.BibleLintService
import com.rotalex.videostudio.core.engine.series.SeriesPlanner
import java.nio.file.Files
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * `bio` (T25) — generates one self-contained link-in-bio page per
 * account under `fabrica-guiones/bio/` plus a copy under
 * `download/bio-<cuenta>.html`. Accounts without a complete bio
 * block are reported (`B1`/`B2`) and skipped; `--gate` exits 1 on
 * any FAIL finding.
 */
class BioCommand : CliktCommand(name = "bio") {
    override fun help(context: Context): String = "Self-contained link-in-bio page per account (T25)."

    private val legacy by option("--legacy").path()
    private val gate by option("--gate").flag()
    private val json by option("--json").flag()

    override fun run() {
        val payload = legacy ?: Workspace.detect().root
        val fabrica = payload.resolve("fabrica-guiones")
        val generator = BioPageGenerator()

        val bios = try {
            generator.readLegacyBios(payload)
        } catch (error: Exception) {
            echo("Could not read legacy cuentas.yml: ${error.message}")
            throw ProgramResult(5)
        }
        val accounts: List<BioAccountInput> = if (bios != null) {
            try {
                IdentityChecker().readLegacyAccounts(payload)?.map { account ->
                    BioAccountInput(id = account.id, seed = account.seed, block = bios[account.id])
                } ?: emptyList()
            } catch (error: Exception) {
                echo("Could not read legacy cuentas.yml: ${error.message}")
                throw ProgramResult(5)
            }
        } else {
            FileAccountStore(Workspace.detect().root).list().map { account ->
                BioAccountInput(id = account.id, seed = account.seed, block = null)
            }
        }

        val findings = generator.bioFindings(accounts).toMutableList()

        val guionesDir = fabrica.resolve("guiones")
        val scriptShaBySlug = if (Files.isDirectory(guionesDir)) {
            val files = Files.list(guionesDir).use { stream ->
                stream
                    .filter { Files.isRegularFile(it) }
                    .filter { it.fileName.toString().startsWith("guion") && it.fileName.toString().endsWith(".yaml") }
                    .sorted()
                    .toList()
            }
            files.associate { file ->
                BibleLintService.slugOf(file.fileName.toString()) to ManifestIndex.sha256Hex(file)
            }
        } else {
            emptyMap()
        }
        val packageShas = ManifestIndex.scan(payload).map { it.sha256 }.toSet()
        val series = SeriesPlanner().readSeries(payload)

        val ready = accounts.filter { account ->
            val block = account.block
            block != null && !block.handle.isNullOrBlank() &&
                !block.bio.isNullOrBlank() && !block.offer.isNullOrBlank()
        }
        val generated = mutableListOf<String>()
        val lines = mutableListOf<String>()
        lines += "# Link-in-bio per account (T25)"
        lines += ""

        val bioDir = fabrica.resolve("bio")
        val downloadDir = payload.resolve("download")
        Files.createDirectories(bioDir)
        Files.createDirectories(downloadDir)

        for (account in accounts) {
            val block = account.block
            if (block == null || account !in ready) {
                lines += "- **${account.id}**: NO bio (fix bio_por_cuenta in cuentas.yml)"
                continue
            }
            val others = ready
                .filter { it.id != account.id }
                .map { other -> BioCrossLink(name = other.id, handle = other.block!!.handle!!) }
            val episodes = generator.episodesOf(account.id, series, scriptShaBySlug, packageShas)
            val html = generator.htmlFor(account, block, episodes, others)
            val destination = bioDir.resolve("${account.id}.html")
            Files.writeString(destination, html)
            Files.copy(destination, downloadDir.resolve("bio-${account.id}.html"))
            generated += account.id
            lines += "- **${account.id}**: bio/${account.id}.html + download/bio-${account.id}.html " +
                "(@${block.handle} · ${episodes.size} EPs · ${others.size} cross-links)"
            if (account.seed.isNotEmpty() && account.seed !in html) {
                findings += BioFinding(
                    "FAIL",
                    "B3-seed",
                    "${account.id}: HTML without the account color seed",
                )
            }
        }

        val fails = findings.count { it.severity == "FAIL" }
        val report = BioReport(accounts = generated, findings = findings)

        if (json) {
            echo(Json { prettyPrint = true; encodeDefaults = true }.encodeToString(report))
        } else {
            echo(lines.joinToString("\n"))
        }

        if (gate) {
            if (fails > 0) {
                echo()
                echo("GATE link_bio: $fails FAIL")
                for (finding in findings.filter { it.severity == "FAIL" }) {
                    echo("  ${finding.rule}: ${finding.detail}")
                }
                throw ProgramResult(1)
            }
            echo()
            echo("GATE link_bio: OK (${generated.size} pages)")
        }
    }
}
