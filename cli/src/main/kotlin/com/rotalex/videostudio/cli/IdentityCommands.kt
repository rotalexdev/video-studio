package com.rotalex.videostudio.cli

import com.github.ajalt.clikt.core.CliktCommand
import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.core.ProgramResult
import com.github.ajalt.clikt.parameters.options.flag
import com.github.ajalt.clikt.parameters.options.help
import com.github.ajalt.clikt.parameters.options.option
import com.github.ajalt.clikt.parameters.types.path
import com.rotalex.videostudio.core.accounts.FileAccountStore
import com.rotalex.videostudio.core.data.Workspace
import com.rotalex.videostudio.core.domain.IdentityReport
import com.rotalex.videostudio.core.engine.audio.VoiceProfileLoader
import com.rotalex.videostudio.core.engine.identity.IdentityAccountInput
import com.rotalex.videostudio.core.engine.identity.IdentityBibleInput
import com.rotalex.videostudio.core.engine.identity.IdentityChecker
import com.rotalex.videostudio.core.engine.identity.IdentityStackingInput
import com.rotalex.videostudio.core.engine.script.BibleLintService
import com.rotalex.videostudio.core.engine.script.LegacyScriptReader
import java.nio.file.Files
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * `identity` (T17) — visual identity consolidation and consistency.
 * `--hojas` writes one canonical sheet per account under
 * `fabrica-guiones/identidad/`; `--check` (the default) evaluates
 * C1–C5 over the matrix. Accounts come from the legacy
 * `cuentas.yml` when present, otherwise from the canonical store.
 * `--gate` exits 1 on FAIL findings.
 */
class IdentityCommand : CliktCommand(name = "identity") {
    override fun help(context: Context): String = "Per-account identity sheets and C1-C5 consistency check (T17)."

    private val legacy by option("--legacy").path()
    private val hojas by option("--hojas").flag().help("Write one canonical identity sheet per account.")
    private val check by option("--check").flag()
    private val gate by option("--gate").flag()
    private val json by option("--json").flag()

    override fun run() {
        val payload = legacy ?: Workspace.detect().root
        val workspace = Workspace.detect()
        val checker = IdentityChecker()
        val store = FileAccountStore(workspace.root)
        val legacyMode = Files.isRegularFile(
            payload.resolve("fabrica-guiones").resolve("cuentas.yml"),
        )

        val accounts = try {
            checker.readLegacyAccounts(payload)
        } catch (error: Exception) {
            echo("Could not read legacy cuentas.yml: ${error.message}")
            throw ProgramResult(5)
        } ?: store.list().map { account ->
            IdentityAccountInput(
                id = account.id,
                seed = account.seed,
                variant = account.variant,
                voiceId = account.voiceId,
                personality = account.personality ?: "",
                bandStyle = account.band.style,
                retimingGapS = account.recipe.retiming.gapS,
                retimingHookPlusS = account.recipe.retiming.hookPlusS,
                retimingCtaPlusS = account.recipe.retiming.ctaPlusS,
                stacking = account.recipe.stacking.map { stacking ->
                    IdentityStackingInput(
                        on = stacking.target,
                        card = stacking.card,
                        paramsText = stacking.params.entries
                            .joinToString(", ") { (key, value) -> "$key=$value" },
                    )
                },
                schedule = account.publication?.schedule ?: "",
                captionTone = account.publication?.captionTone ?: "",
                hashtags = account.publication?.hashtags ?: emptyList(),
            )
        }

        val scriptAccounts = scriptAccounts(payload)
        val packages = checker.packagesOf(payload)

        if (hojas) {
            val voices = loadVoices(payload)
            val sheetsDir = checker.sheetsDir(payload)
            Files.createDirectories(sheetsDir)
            for (account in accounts) {
                val bible = if (legacyMode) {
                    checker.readLegacyBible(payload, account.id)
                } else {
                    store.get(account.id)?.bible?.let { bible ->
                        IdentityBibleInput(
                            tone = bible.tone,
                            treatment = bible.treatment,
                            maxWords = bible.maxWords,
                            averageMax = bible.averageMax,
                            avoidedVocab = bible.avoidedVocab,
                        )
                    }
                }
                val text = checker.sheet(
                    account = account,
                    voice = voices[account.voiceId],
                    bible = bible,
                    palette = checker.paletteOf(payload, account.id),
                    scriptSlugs = scriptAccounts
                        .filter { it.second == account.id }
                        .map { it.first },
                    packageSlugs = packages
                        .filter { it.account == account.id }
                        .map { it.slug },
                )
                val sheetFile = sheetsDir.resolve("${account.id}.md")
                Files.writeString(sheetFile, text)
                echo("sheet: $sheetFile")
            }
            // --hojas alone mirrors the legacy tool: sheets only.
            if (!check) return
        }

        val findings = checker.check(
            accounts = accounts,
            scriptAccounts = scriptAccounts,
            packages = packages,
            colorPackExistsByAccount = accounts.associate { account ->
                account.id to checker.colorPackExists(payload, account.id)
            },
        )
        val report = IdentityReport(findings)
        val fails = findings.count { it.severity == "FAIL" }
        val warnings = findings.size - fails

        if (json) {
            echo(Json { prettyPrint = true; encodeDefaults = true }.encodeToString(report))
        } else {
            echo("# Identity — check ($fails FAIL, $warnings warnings)")
            echo()
            if (findings.isEmpty()) {
                echo("Matrix consistent: 0 findings.")
            } else {
                for (finding in findings) {
                    echo("- [${finding.severity}] ${finding.rule} (${finding.account}): ${finding.detail}")
                }
            }
            echo()
            echo("IDENTITY: $fails FAIL · $warnings warnings")
        }

        if (gate && fails > 0) {
            throw ProgramResult(1)
        }
    }

    private fun scriptAccounts(payload: java.nio.file.Path): List<Pair<String, String>> {
        val guionesDir = payload.resolve("fabrica-guiones").resolve("guiones")
        if (!Files.isDirectory(guionesDir)) return emptyList()
        val reader = LegacyScriptReader()
        val files = Files.list(guionesDir).use { stream ->
            stream
                .filter { Files.isRegularFile(it) }
                .filter { it.fileName.toString().startsWith("guion") && it.fileName.toString().endsWith(".yaml") }
                .sorted()
                .toList()
        }
        return files.mapNotNull { file ->
            val script = runCatching { reader.read(file) }.getOrNull() ?: return@mapNotNull null
            BibleLintService.slugOf(file.fileName.toString()) to script.account
        }
    }

    private fun loadVoices(
        payload: java.nio.file.Path,
    ): Map<String, com.rotalex.videostudio.core.domain.VoiceProfile> {
        val file = payload.resolve("skills").resolve("colab-farm").resolve("voces.yml")
        if (!Files.isRegularFile(file)) return emptyMap()
        return runCatching { VoiceProfileLoader().load(file) }
            .getOrDefault(emptyList())
            .associateBy { it.id }
    }
}
