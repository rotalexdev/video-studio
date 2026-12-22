package com.rotalex.videostudio.cli

import com.github.ajalt.clikt.core.CliktCommand
import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.core.ProgramResult
import com.github.ajalt.clikt.parameters.arguments.argument
import com.github.ajalt.clikt.parameters.options.flag
import com.github.ajalt.clikt.parameters.options.default
import com.github.ajalt.clikt.parameters.options.help
import com.github.ajalt.clikt.parameters.options.option
import com.github.ajalt.clikt.parameters.types.double
import com.github.ajalt.clikt.parameters.types.path
import com.rotalex.videostudio.core.accounts.FileAccountStore
import com.rotalex.videostudio.core.data.Workspace
import com.rotalex.videostudio.core.domain.WordLintReport
import com.rotalex.videostudio.core.domain.AdaptationFinding
import com.rotalex.videostudio.core.engine.ab.AbHookPlanner
import com.rotalex.videostudio.core.engine.ab.HookBibleInput
import com.rotalex.videostudio.core.engine.ab.HookScriptInput
import com.rotalex.videostudio.core.engine.adapt.AccountAdapter
import com.rotalex.videostudio.core.engine.collision.CollisionChecker
import com.rotalex.videostudio.core.engine.collision.CollisionScriptInput
import com.rotalex.videostudio.core.engine.identity.IdentityChecker
import com.rotalex.videostudio.core.engine.vault.VaultBuilder
import com.rotalex.videostudio.core.engine.vault.VaultScriptInput
import java.time.LocalDate
import com.rotalex.videostudio.core.engine.script.BibleLintService
import com.rotalex.videostudio.core.engine.script.LegacyScriptReader
import com.rotalex.videostudio.core.engine.script.ScriptValidator
import com.rotalex.videostudio.core.engine.script.WordFilter
import com.rotalex.videostudio.core.engine.script.WordListLoader
import java.nio.file.Files
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

class ScriptCommand : CliktCommand(name = "script") {
    override fun help(context: Context): String = "Work on scripts: validate, lint, A/B and adapt scripts."

    override fun run() = Unit
}

class ScriptValidateCommand : CliktCommand(name = "validate") {
    override fun help(context: Context): String = "Validate a script against its guionstyle."

    private val file by argument("file").path()
    private val gate by option("--gate").flag()
    private val json by option("--json").flag()

    override fun run() {
        val script = try {
            LegacyScriptReader().read(file)
        } catch (error: IllegalArgumentException) {
            echo(error.message)
            throw ProgramResult(5)
        }
        val validation = ScriptValidator().validate(script)

        if (json) {
            echo(Json { prettyPrint = true; encodeDefaults = true }.encodeToString(validation))
        } else {
            echo("script: $file")
            validation.checks.forEach { check ->
                echo("${if (check.ok) "PASS" else "FAIL"} ${check.id} — ${check.detail}")
            }
            val passed = validation.checks.count { it.ok }
            echo("${if (validation.ok) "valid" else "invalid"}: $passed/${validation.checks.size} checks passed")
        }

        if (gate && !validation.ok) {
            throw ProgramResult(1)
        }
    }
}

class ScriptLintCommand : CliktCommand(name = "lint") {
    override fun help(context: Context): String = "Word-filter and bible lint over scripts or captions."

    private val path by argument("path").path()
    private val words by option("--words").path().help("Path to the word list file.")
    private val captionsDir by option("--captions").path()
    private val gate by option("--gate").flag()
    private val json by option("--json").flag()

    override fun run() {
        if (!Files.exists(path)) {
            echo("Path not found: $path")
            throw ProgramResult(5)
        }
        val files = if (Files.isDirectory(path)) {
            Files.list(path).use { stream ->
                stream
                    .filter { Files.isRegularFile(it) }
                    .filter {
                        val name = it.fileName.toString()
                        name.endsWith(".yaml") || name.endsWith(".yml")
                    }
                    .sorted()
                    .toList()
            }
        } else {
            listOf(path)
        }
        if (files.isEmpty()) {
            echo("No scripts found in $path")
            throw ProgramResult(5)
        }

        val loader = WordListLoader()
        val wordList = try {
            if (words != null) loader.load(words!!) else loader.loadBundled()
        } catch (error: IllegalArgumentException) {
            echo(error.message)
            throw ProgramResult(5)
        }
        val reader = LegacyScriptReader()
        val scripts = try {
            files.map { file -> BibleLintService.slugOf(file.fileName.toString()) to reader.read(file) }
        } catch (error: IllegalArgumentException) {
            echo(error.message)
            throw ProgramResult(5)
        }

        val filter = WordFilter(wordList)
        val findings = scripts.flatMap { (slug, script) ->
            val fromScript = filter.scanScript(slug, script)
            val fromCaptions = captionsDir?.let { filter.scanCaptions(slug, script.account, it) }
                ?: emptyList()
            fromScript + fromCaptions
        }
        val blocking = findings.count { it.severity == "blocking" }
        val soft = findings.size - blocking

        if (json) {
            echo(Json { prettyPrint = true; encodeDefaults = true }.encodeToString(WordLintReport(findings, wordList.entries.size)))
        } else if (findings.isEmpty()) {
            echo("Clean: no risky terms found (${wordList.entries.size} terms).")
        } else {
            val sorted = findings.sortedWith(compareBy({ it.severity != "blocking" }, { it.slug }))
            for (finding in sorted) {
                echo(
                    "${finding.severity.uppercase()} ${finding.slug} ${finding.beat}/${finding.field} " +
                        "${finding.category} ${finding.term} -> ${finding.replacement}",
                )
            }
            echo("Result: $blocking blocking, $soft soft findings (${wordList.entries.size} terms)")
        }

        if (gate && blocking > 0) {
            throw ProgramResult(1)
        }
    }
}

/**
 * `script ab` (T26) — A/B hook experiments: validated variant hooks
 * from other scripts of the matrix. `--escribir <slug>:<n>` writes
 * the variant script under `ab/` (never in `guiones/`). The gate
 * always passes: blocked candidates are never proposed.
 */
class ScriptAbCommand : CliktCommand(name = "ab") {
    override fun help(context: Context): String = "A/B hook variant experiments from matrix hooks (T26)."

    private val legacy by option("--legacy").path()
    private val escribir by option("--escribir")
        .help("Write variant N of a slug (SLUG:N) under the destination dir")
    private val destino by option("--destino").path().help("Destination directory for written variants.")
    private val words by option("--words").path().help("Path to the word list file.")
    private val gate by option("--gate").flag()
    private val json by option("--json").flag()

    override fun run() {
        val payload = legacy ?: Workspace.detect().root
        val guionesDir = payload.resolve("fabrica-guiones").resolve("guiones")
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
        val reader = LegacyScriptReader()
        val inputs = try {
            files.map { file ->
                val script = reader.read(file)
                HookScriptInput(
                    slug = BibleLintService.slugOf(file.fileName.toString()),
                    account = script.account,
                    fileName = file.fileName.toString(),
                    script = script,
                )
            }
        } catch (error: IllegalArgumentException) {
            echo(error.message)
            throw ProgramResult(5)
        }

        val wordList = words?.let { WordListLoader().load(it) } ?: WordListLoader().loadBundled()
        val planner = AbHookPlanner(wordList)
        val store = FileAccountStore(Workspace.detect().root)
        fun bibleOf(account: String): HookBibleInput =
            planner.readLegacyBible(payload, account)
                ?: store.get(account)?.bible?.let { bible ->
                    HookBibleInput(
                        forbiddenPhrases = bible.forbiddenPhrases,
                        avoidedVocab = bible.avoidedVocab,
                        maxWords = bible.maxWords,
                    )
                }
                ?: HookBibleInput()

        val report = planner.report(inputs, ::bibleOf)

        val escribirSpec = escribir
        if (escribirSpec != null) {
            val parts = escribirSpec.split(":")
            val variantNumber = parts.getOrNull(1)?.toIntOrNull()
            if (parts.size != 2 || variantNumber == null) {
                echo("[error] --escribir expects SLUG:N, got $escribirSpec")
                throw ProgramResult(5)
            }
            val slug = parts[0]
            val experiment = report.experiments.firstOrNull { it.slug == slug }
            if (experiment == null || variantNumber !in 1..experiment.variants.size) {
                echo("[error] $slug has no variant $variantNumber")
                throw ProgramResult(5)
            }
            val source = inputs.first { it.slug == slug }
            val variant = experiment.variants[variantNumber - 1]
            val destinationDir = destino ?: payload.resolve("fabrica-guiones").resolve("ab")
            val targetDir = destinationDir.resolve(slug)
            Files.createDirectories(targetDir)
            val target = targetDir.resolve(planner.variantFileName(source.fileName, variantNumber))
            Files.writeString(
                target,
                planner.variantScriptYaml(source.script, slug, variantNumber, variant),
            )
            echo("[ok] variant written: $target")
        }

        if (json) {
            echo(Json { prettyPrint = true; encodeDefaults = true }.encodeToString(report))
        } else {
            val summary = report.summary
            echo("# ab_hooks (T26) — A/B hooks")
            echo()
            echo(
                "${summary.withVariants}/${summary.scripts} scripts with proposed variants · " +
                    "${summary.totalVariants} variants · publish the pair, measure (T9), bake the winner",
            )
            echo()
            for (experiment in report.experiments) {
                echo("**${experiment.slug}** (${experiment.account})")
                echo("- original: \"${experiment.original}\"")
                experiment.variants.forEachIndexed { index, variant ->
                    val marker = if (variant.crossVoice) " (cross-voice)" else ""
                    echo(
                        "- variant ${index + 1}$marker <- ${variant.origin}: \"${variant.text}\" " +
                            "(${variant.checks.words} words, checks OK)",
                    )
                }
            }
            if (report.findings.isNotEmpty()) {
                echo()
                for (finding in report.findings) {
                    echo("- [${finding.severity}] ${finding.rule}: ${finding.detail}")
                }
            }
        }

        if (gate) {
            echo()
            echo("GATE ab_hooks: OK (${report.findings.size} warnings, 0 fails)")
        }
    }
}

/**
 * `script adapt` (T32) — cross-account adaptation drafts. Default
 * prints the origin→destination feasibility matrix; `--escribir
 * <slug>:<cuenta>` writes the mechanical draft under
 * `adaptaciones/` (never into `guiones/`).
 */
class ScriptAdaptCommand : CliktCommand(name = "adapt") {
    override fun help(context: Context): String = "Cross-account adaptation drafts with destination-bible review (T32)."

    private val legacy by option("--legacy").path()
    private val escribir by option("--escribir")
        .help("Write the adaptation draft for SLUG:DESTINATION_ACCOUNT")
    private val words by option("--words").path().help("Path to the word list file.")
    private val gate by option("--gate").flag()
    private val json by option("--json").flag()

    override fun run() {
        val payload = legacy ?: Workspace.detect().root
        val fabrica = payload.resolve("fabrica-guiones")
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
        val reader = LegacyScriptReader()
        val inputs = try {
            files.map { file ->
                val script = reader.read(file)
                HookScriptInput(
                    slug = BibleLintService.slugOf(file.fileName.toString()),
                    account = script.account,
                    fileName = file.fileName.toString(),
                    script = script,
                )
            }
        } catch (error: IllegalArgumentException) {
            echo(error.message)
            throw ProgramResult(5)
        }

        val store = FileAccountStore(Workspace.detect().root)
        val accounts = try {
            IdentityChecker().readLegacyAccounts(payload)?.map { it.id }
        } catch (error: Exception) {
            echo("Could not read legacy cuentas.yml: ${error.message}")
            throw ProgramResult(5)
        } ?: store.list().map { it.id }

        val wordList = words?.let { WordListLoader().load(it) } ?: WordListLoader().loadBundled()
        val adapter = AccountAdapter(wordList)
        val abPlanner = AbHookPlanner(wordList)
        fun bibleOf(account: String): HookBibleInput =
            abPlanner.readLegacyBible(payload, account)
                ?: store.get(account)?.bible?.let { bible ->
                    HookBibleInput(
                        forbiddenPhrases = bible.forbiddenPhrases,
                        avoidedVocab = bible.avoidedVocab,
                        maxWords = bible.maxWords,
                    )
                }
                ?: HookBibleInput()

        val manualFile = fabrica.resolve("boveda").resolve("manual.yml")
        val manualText = if (Files.isRegularFile(manualFile)) Files.readString(manualFile) else null
        val (vaultItems, vaultFindings) = VaultBuilder().build(
            inputs.map { VaultScriptInput(it.slug, it.account, it.script) },
            manualText,
        )

        val findings = mutableListOf<AdaptationFinding>()
        val writtenFiles = mutableListOf<String>()

        val escribirSpec = escribir
        if (escribirSpec != null) {
            val separator = escribirSpec.indexOf(':')
            if (separator <= 0) {
                echo("[error] --escribir expects SLUG:ACCOUNT, got $escribirSpec")
                throw ProgramResult(5)
            }
            val slug = escribirSpec.substring(0, separator)
            val destination = escribirSpec.substring(separator + 1)
            val source = inputs.firstOrNull { it.slug == slug }
            if (source == null || destination !in accounts) {
                echo("[error] slug '$slug' or account '$destination' does not exist")
                throw ProgramResult(5)
            }
            findings += vaultFindings.map { finding ->
                AdaptationFinding(finding.severity, finding.rule, finding.detail)
            }
            val bible = bibleOf(destination)
            val reviews = adapter.reviewBeats(source.script, destination, bible)
            val cta = adapter.ctaOfDestination(vaultItems, destination)
            if (cta == null) {
                findings += AdaptationFinding(
                    "AVISO",
                    "A2-sin-cta",
                    "$destination: no CTA in the vault — the CTA stayed the origin one, rewrite it by hand",
                )
            }
            val ctaIndex = source.script.beats.indexOfLast { beat ->
                beat.role.lowercase() == "cta" || beat.id == "cta"
            }
            val adaptedBeats = source.script.beats.mapIndexed { index, beat ->
                if (cta != null && index == ctaIndex) beat.copy(voice = cta.text) else beat
            }
            val adapted = source.script.copy(account = destination, beats = adaptedBeats)
            val draftYaml = adapter.draftYaml(
                source = source.script,
                originSlug = slug,
                destination = destination,
                dateIso = LocalDate.now().toString(),
                reviewsByBeat = reviews,
                destinationCta = cta,
            )
            val adaptDir = fabrica.resolve("adaptaciones")
            Files.createDirectories(adaptDir)
            val target = adaptDir.resolve(adapter.draftFileName(source.fileName, destination))
            Files.writeString(target, draftYaml)
            writtenFiles += target.toString()
            echo("[ok] draft written: $target")

            val blocking = adapter.blockingTermsOfDraft(adapted, destination)
            if (blocking.isNotEmpty()) {
                findings += AdaptationFinding(
                    "FAIL",
                    "A1-bloqueante",
                    "draft ${target.fileName}: blocking terms $blocking — DO NOT publish until rewritten",
                )
            }
            val flagged = reviews.values.count { it.flags.isNotEmpty() }
            if (flagged > 0) {
                findings += AdaptationFinding(
                    "AVISO",
                    "A3-revision-pendiente",
                    "draft ${target.fileName}: $flagged beats flagged for voice review " +
                        "(see adaptacion.beats_a_revisar)",
                )
            }
        }

        val feasibility = adapter.feasibility(inputs, accounts, vaultItems, ::bibleOf)
        val report = adapter.report(feasibility, writtenFiles, findings)
        val summary = report.summary

        if (json) {
            echo(Json { prettyPrint = true; encodeDefaults = true }.encodeToString(report))
        } else {
            echo("# adaptador (T32) — cross-account adapter")
            echo()
            echo(
                "Origin→destination pairs: ${summary.pairs} · clean: ${summary.clean} · " +
                    "needs review: ${summary.needsReview} · drafts written: ${summary.written}",
            )
            echo()
            for (row in feasibility) {
                val ctaText = if (row.destinationCtaAvailable) "yes" else "NO"
                echo(
                    "- **${row.origin}** -> ${row.destination}: ${row.verdict} " +
                        "(${row.beatsToReview}/${row.beats} beats to review · destination CTA: $ctaText)",
                )
            }
            if (findings.isNotEmpty()) {
                echo()
                for (finding in findings) {
                    echo("- [${finding.severity}] ${finding.rule}: ${finding.detail}")
                }
            }
        }

        if (gate) {
            if (summary.fails > 0) {
                echo()
                echo("GATE adaptador: ${summary.fails} FAIL")
                throw ProgramResult(1)
            }
            echo()
            echo("GATE adaptador: OK (${summary.warnings} warnings)")
        }
    }
}

/**
 * `script collision` (T15) — pairwise topic-collision report over
 * the official scripts (plus `--nuevo` against the corpus).
 * Writes `reportes/anticolision.{md,json}` in the legacy shape.
 * `--gate` exits 1 when any pair clashes.
 */
class ScriptCollisionCommand : CliktCommand(name = "collision") {
    override fun help(context: Context): String = "Pairwise topic-collision report over the script corpus (T15)."

    private val legacy by option("--legacy").path()
    private val nuevo by option("--nuevo").path()
        .help("New script file to compare against the corpus")
    private val umbralAviso by option("--umbral-aviso").double()
        .default(CollisionChecker.DEFAULT_WARNING_THRESHOLD)
        .help("Warning threshold.")
    private val umbralChoque by option("--umbral-choque").double()
        .default(CollisionChecker.DEFAULT_CLASH_THRESHOLD)
        .help("Collision threshold.")
    private val gate by option("--gate").flag()
    private val json by option("--json").flag()

    override fun run() {
        val payload = legacy ?: Workspace.detect().root
        val fabrica = payload.resolve("fabrica-guiones")
        val guionesDir = fabrica.resolve("guiones")
        if (!Files.isDirectory(guionesDir)) {
            echo("Scripts directory not found: $guionesDir")
            throw ProgramResult(5)
        }
        val reader = LegacyScriptReader()
        val files = Files.list(guionesDir).use { stream ->
            stream
                .filter { Files.isRegularFile(it) }
                .filter { it.fileName.toString().startsWith("guion") && it.fileName.toString().endsWith(".yaml") }
                .sorted()
                .toList()
        }
        val corpus = files.mapNotNull { file ->
            val script = runCatching { reader.read(file) }.getOrNull() ?: return@mapNotNull null
            CollisionScriptInput(
                slug = BibleLintService.slugOf(file.fileName.toString()),
                account = script.account,
                script = script,
            )
        }.toMutableList()

        val nuevoFile = nuevo
        if (nuevoFile != null) {
            if (!Files.isRegularFile(nuevoFile)) {
                echo("[error] $nuevoFile does not exist")
                throw ProgramResult(5)
            }
            val script = try {
                reader.read(nuevoFile)
            } catch (error: IllegalArgumentException) {
                echo(error.message)
                throw ProgramResult(5)
            }
            val stem = nuevoFile.fileName.toString()
                .removeSuffix(".yaml").removeSuffix(".yml")
            corpus += CollisionScriptInput(
                slug = stem.replace("guion-", "NUEVO-"),
                account = script.account,
                script = script,
            )
        }

        val report = CollisionChecker().check(corpus, umbralAviso, umbralChoque)

        val reportesDir = fabrica.resolve("reportes")
        Files.createDirectories(reportesDir)
        Files.writeString(
            reportesDir.resolve("anticolision.json"),
            Json { prettyPrint = true; encodeDefaults = true }
                .encodeToString(legacyCollisionJson(report)) + "\n",
        )
        Files.writeString(
            reportesDir.resolve("anticolision.md"),
            renderCollisionMarkdown(report, corpus.size) + "\n",
        )

        if (json) {
            echo(Json { prettyPrint = true; encodeDefaults = true }.encodeToString(report))
        } else {
            echo(
                "== ANTICOLISION: ${report.pairs.size} pairs · " +
                    "${report.clashes.size} clashes · ${report.warnings.size} warnings ==",
            )
            fun label(pair: com.rotalex.videostudio.core.domain.CollisionPair): String =
                if (pair.accountA == pair.accountB) {
                    "[same account: ${pair.accountA}]"
                } else {
                    "[different accounts]"
                }
            for (pair in report.clashes + report.warnings) {
                val kind = if (pair in report.clashes) "CLASH" else "warning"
                echo("  $kind ${format2(pair.sim)} ${pair.via.padEnd(12)} ${pair.a} × ${pair.b} ${label(pair)}")
            }
            echo("[ok] ${reportesDir.resolve("anticolision.md")}")
        }

        if (gate && report.clashes.isNotEmpty()) {
            echo("[gate] CLASH detected")
            throw ProgramResult(1)
        }
    }

    private fun legacyCollisionJson(
        report: com.rotalex.videostudio.core.domain.CollisionReport,
    ): kotlinx.serialization.json.JsonObject {
        fun pairJson(pair: com.rotalex.videostudio.core.domain.CollisionPair) =
            kotlinx.serialization.json.buildJsonObject {
                put("a", kotlinx.serialization.json.JsonPrimitive(pair.a))
                put("b", kotlinx.serialization.json.JsonPrimitive(pair.b))
                put("cuenta_a", kotlinx.serialization.json.JsonPrimitive(pair.accountA))
                put("cuenta_b", kotlinx.serialization.json.JsonPrimitive(pair.accountB))
                put("sim", kotlinx.serialization.json.JsonPrimitive(pair.sim))
                put("via", kotlinx.serialization.json.JsonPrimitive(pair.via))
            }
        return kotlinx.serialization.json.buildJsonObject {
            put("pares", kotlinx.serialization.json.JsonArray(report.pairs.map { pairJson(it) }))
            put("choques", kotlinx.serialization.json.JsonArray(report.clashes.map { pairJson(it) }))
            put("avisos", kotlinx.serialization.json.JsonArray(report.warnings.map { pairJson(it) }))
            put(
                "umbrales",
                kotlinx.serialization.json.buildJsonObject {
                    put("aviso", kotlinx.serialization.json.JsonPrimitive(report.warningThreshold))
                    put("choque", kotlinx.serialization.json.JsonPrimitive(report.clashThreshold))
                },
            )
        }
    }

    private fun renderCollisionMarkdown(
        report: com.rotalex.videostudio.core.domain.CollisionReport,
        corpusSize: Int,
    ): String {
        val lines = mutableListOf<String>()
        lines += "# Topic anticollision — $corpusSize scripts, ${report.pairs.size} pairs"
        lines += ""
        fun etiqueta(pair: com.rotalex.videostudio.core.domain.CollisionPair): String =
            if (pair.accountA == pair.accountB) {
                "[same account: ${pair.accountA}]"
            } else {
                "[different accounts]"
            }
        if (report.clashes.isNotEmpty()) {
            lines += "## CLASHES (sim >= ${format2(report.clashThreshold)}) — rethink before producing"
            for (pair in report.clashes) {
                lines += "- ${pair.a} × ${pair.b} — sim ${format2(pair.sim)} via ${pair.via} ${etiqueta(pair)}"
            }
            lines += ""
        }
        if (report.warnings.isNotEmpty()) {
            lines += "## WARNINGS (sim >= ${format2(report.warningThreshold)}) — shared language, review the angle"
            for (pair in report.warnings) {
                lines += "- ${pair.a} × ${pair.b} — sim ${format2(pair.sim)} via ${pair.via} ${etiqueta(pair)}"
            }
            lines += ""
        }
        if (report.clashes.isEmpty() && report.warnings.isEmpty()) {
            lines += "No clashes or warnings: clean matrix."
            lines += ""
        }
        lines += "## All pairs (sorted by similarity)"
        lines += ""
        lines += "| sim | via | pair |"
        lines += "|---|---|---|"
        for (pair in report.pairs) {
            lines += "| ${format2(pair.sim)} | ${pair.via} | ${pair.a} × ${pair.b} |"
        }
        lines += ""
        lines += "Thresholds: warning ${format2(report.warningThreshold)} / clash " +
            "${format2(report.clashThreshold)} (calibrated on the 2026-11 matrix)."
        return lines.joinToString("\n")
    }

    private fun format2(value: Double): String {
        val scaled = kotlin.math.round(value * 100).toInt()
        return "${scaled / 100}.${(scaled % 100).toString().padStart(2, '0')}"
    }
}
