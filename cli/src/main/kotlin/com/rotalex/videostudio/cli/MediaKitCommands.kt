package com.rotalex.videostudio.cli

import com.github.ajalt.clikt.core.CliktCommand
import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.core.ProgramResult
import com.github.ajalt.clikt.parameters.options.flag
import com.github.ajalt.clikt.parameters.options.option
import com.github.ajalt.clikt.parameters.types.path
import com.rotalex.videostudio.core.accounts.FileAccountStore
import com.rotalex.videostudio.core.data.Workspace
import com.rotalex.videostudio.core.domain.MediaKitReport
import com.rotalex.videostudio.core.engine.bio.BioPageGenerator
import com.rotalex.videostudio.core.engine.identity.IdentityBibleInput
import com.rotalex.videostudio.core.engine.identity.IdentityChecker
import com.rotalex.videostudio.core.engine.mediakit.MediaKitAccountInput
import com.rotalex.videostudio.core.engine.mediakit.MediaKitGenerator
import com.rotalex.videostudio.core.engine.mediakit.mediaKitMissingBio
import com.rotalex.videostudio.core.engine.series.SeriesPlanner
import java.nio.file.Files
import java.time.LocalDate
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * `mediakit` (T38) — one deterministic media-kit PDF page per
 * account under `fabrica-guiones/mediakit/`. Accounts without a
 * bio block fail `M1-sin-bio` and produce no page. `--cuenta`
 * limits generation to one account; `--gate` exits 1 on findings.
 */
class MediaKitCommand : CliktCommand(name = "mediakit") {
    override fun help(context: Context): String = "Deterministic one-page media kit PDF per account (T38)."

    private val legacy by option("--legacy").path()
    private val cuenta by option("--cuenta")
    private val gate by option("--gate").flag()
    private val json by option("--json").flag()

    override fun run() {
        val payload = legacy ?: Workspace.detect().root
        val fabrica = payload.resolve("fabrica-guiones")
        val generator = MediaKitGenerator()
        val identity = IdentityChecker()
        val store = FileAccountStore(Workspace.detect().root)

        val bios = try {
            BioPageGenerator().readLegacyBios(payload)
        } catch (error: Exception) {
            echo("Could not read legacy cuentas.yml: ${error.message}")
            throw ProgramResult(5)
        }
        val identityAccounts = try {
            identity.readLegacyAccounts(payload)
        } catch (error: Exception) {
            echo("Could not read legacy cuentas.yml: ${error.message}")
            throw ProgramResult(5)
        } ?: store.list().map { account ->
            com.rotalex.videostudio.core.engine.identity.IdentityAccountInput(
                id = account.id,
                seed = account.seed,
                voiceId = account.voiceId,
                personality = account.personality ?: "",
                bandStyle = account.band.style,
                schedule = account.publication?.schedule ?: "",
                captionTone = account.publication?.captionTone ?: "",
                hashtags = account.publication?.hashtags ?: emptyList(),
            )
        }

        val kitAccounts = generator.kitAccounts(payload)
        val series = SeriesPlanner().readSeries(payload)
        val outputDir = fabrica.resolve("mediakit")
        Files.createDirectories(outputDir)

        val findings = mutableListOf<com.rotalex.videostudio.core.domain.MediaKitFinding>()
        val generated = mutableListOf<String>()
        val today = LocalDate.now().toString()

        for (account in identityAccounts) {
            if (cuenta != null && account.id != cuenta) continue
            val bio = bios?.get(account.id)
            if (bio == null) {
                findings += mediaKitMissingBio(account.id)
                continue
            }
            val bible = identity.readLegacyBible(payload, account.id)
                ?: store.get(account.id)?.bible?.let { canonical ->
                    IdentityBibleInput(
                        tone = canonical.tone,
                        treatment = canonical.treatment,
                        maxWords = canonical.maxWords,
                        averageMax = canonical.averageMax,
                        avoidedVocab = canonical.avoidedVocab,
                        preferredVocab = canonical.preferredVocab,
                    )
                }
                ?: IdentityBibleInput()
            val accountSeries = series.firstOrNull { it.account == account.id }
            val pdf = generator.render(
                account = MediaKitAccountInput(
                    id = account.id,
                    seed = account.seed,
                    bio = bio.bio,
                    offer = bio.offer,
                    schedule = account.schedule,
                    hashtags = account.hashtags,
                ),
                bible = bible,
                tokens = generator.tokensOf(payload, account.id),
                series = accountSeries,
                metrics = generator.metricsOf(payload, account.id, kitAccounts),
                generatedOn = today,
            )
            val target = outputDir.resolve("${account.id}.pdf")
            Files.write(target, pdf)
            generated += target.fileName.toString()
            echo("[ok] ${target.fileName} (${Files.size(target) / 1024} KB)")
        }

        val report = MediaKitReport(pdfs = generated, findings = findings)
        if (json) {
            echo(Json { prettyPrint = true; encodeDefaults = true }.encodeToString(report))
        } else {
            echo()
            echo("# mediakit (T38) — media kits")
            echo()
            echo("PDFs: ${generated.size}")
            echo()
            for (name in generated) {
                echo("- mediakit/$name")
            }
            for (finding in findings) {
                echo("- [${finding.severity}] ${finding.rule}: ${finding.detail}")
            }
        }

        if (gate) {
            if (findings.isNotEmpty()) {
                echo()
                echo("GATE mediakit: ${findings.size} FAIL")
                throw ProgramResult(1)
            }
            echo()
            echo("GATE mediakit: OK (${generated.size} PDFs)")
        }
    }
}
