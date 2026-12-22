package com.rotalex.videostudio.cli

import com.github.ajalt.clikt.core.CliktCommand
import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.core.ProgramResult
import com.github.ajalt.clikt.parameters.options.flag
import com.github.ajalt.clikt.parameters.options.option
import com.github.ajalt.clikt.parameters.types.path
import com.rotalex.videostudio.core.accounts.FileAccountStore
import com.rotalex.videostudio.core.data.Workspace
import com.rotalex.videostudio.core.domain.PipelineRunReport
import com.rotalex.videostudio.core.engine.ab.HookBibleInput
import com.rotalex.videostudio.core.engine.audio.AudioQaAnalyzer
import com.rotalex.videostudio.core.engine.board.BoardBuilder
import com.rotalex.videostudio.core.engine.calendar.CalendarPlanner
import com.rotalex.videostudio.core.engine.calendar.CalendarScriptInput
import com.rotalex.videostudio.core.engine.campaign.CampaignPlanner
import com.rotalex.videostudio.core.engine.collision.CollisionChecker
import com.rotalex.videostudio.core.engine.collision.CollisionScriptInput
import com.rotalex.videostudio.core.engine.doctor.ReferenceDoctor
import com.rotalex.videostudio.core.engine.dub.DubPlanner
import com.rotalex.videostudio.core.engine.fatigue.CalendarRead
import com.rotalex.videostudio.core.engine.fatigue.FormatFatigueAnalyzer
import com.rotalex.videostudio.core.engine.identity.IdentityChecker
import com.rotalex.videostudio.core.engine.livesources.HandleChecker
import com.rotalex.videostudio.core.engine.livesources.JdkHttpFetcher
import com.rotalex.videostudio.core.engine.livesources.LiveSourceChecker
import com.rotalex.videostudio.core.engine.manifest.ManifestIndex
import com.rotalex.videostudio.core.engine.optimize.PublicationOptimizer
import com.rotalex.videostudio.core.engine.pacing.PacingAnalyzer
import com.rotalex.videostudio.core.engine.pipeline.PipelinePlanner
import com.rotalex.videostudio.core.engine.pipeline.PipelineRunner
import com.rotalex.videostudio.core.engine.pipeline.PipelineStepExecutor
import com.rotalex.videostudio.core.engine.pipeline.StepVerdict
import com.rotalex.videostudio.core.engine.render.RenderGestorChecker
import com.rotalex.videostudio.core.engine.retention.RetentionAnalyzer
import com.rotalex.videostudio.core.engine.router.IdeaRouter
import com.rotalex.videostudio.core.engine.router.ScriptDestination
import com.rotalex.videostudio.core.engine.script.BibleLintService
import com.rotalex.videostudio.core.engine.script.LegacyScriptReader
import com.rotalex.videostudio.core.engine.script.WordFilter
import com.rotalex.videostudio.core.engine.script.WordListLoader
import com.rotalex.videostudio.core.engine.series.SeriesPlanner
import com.rotalex.videostudio.core.engine.series.SeriesScriptInput
import com.rotalex.videostudio.core.engine.status.TandaStatusChecker
import com.rotalex.videostudio.core.engine.topics.TopicRadar
import com.rotalex.videostudio.core.engine.vault.VaultBuilder
import com.rotalex.videostudio.core.engine.vault.VaultScriptInput
import com.rotalex.videostudio.core.engine.verify.ClaimVerifier
import com.rotalex.videostudio.core.engine.verify.ProcessSearchProvider
import java.nio.file.Files
import java.nio.file.Path
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Shared pipeline command surface: plan (dry-run) or execute the
 * stage DAG in-process through the same services as the individual
 * tools. Execution writes `reportes/pipeline.json` for `--resume`.
 */
abstract class BasePipelineCommand(name: String) : CliktCommand(name = name) {
    protected val legacy by option("--legacy").path()
    protected val dryRun by option("--dry-run").flag()
    protected val strict by option("--strict").flag()
    protected val resume by option("--resume").flag()
    protected val silent by option("--silent").flag()
    protected val gate by option("--gate").flag()
    protected val json by option("--json").flag()

    protected abstract fun stages(): List<String>

    override fun run() {
        val stageList = stages()
        val legacyPath = legacy
        val payload = legacyPath ?: Workspace.detect().root
        val accounts = if (legacyPath != null) {
            PipelinePlanner.countLegacyAccounts(legacyPath)
        } else {
            FileAccountStore(Workspace.detect().root).list().size
        }

        if (dryRun) {
            printPlan(stageList, accounts)
            if (accounts == 0) {
                if (!json) {
                    echo("No accounts configured. Use `account add <id>` or `account import <file.zip>`.")
                }
                throw ProgramResult(5)
            }
            return
        }

        if (accounts == 0) {
            echo("No accounts configured. Use `account add <id>` or `account import <file.zip>`.")
            throw ProgramResult(5)
        }

        val executors = PipelineStepWiring.build(payload, legacyPath)
        val resumeTools = if (resume) {
            PipelineStepWiring.readResumeTools(payload)
        } else {
            emptySet()
        }
        val report = PipelineRunner(executors).run(stageList, strict = strict, resumePassedTools = resumeTools)
        PipelineStepWiring.writeReport(payload, report)

        if (json) {
            echo(Json { prettyPrint = true; encodeDefaults = true }.encodeToString(report))
        } else {
            printExecution(report)
        }
        if (report.failures > 0) throw ProgramResult(1)
    }

    private fun printPlan(stageList: List<String>, accounts: Int) {
        val planReport = PipelinePlanner().buildReport(stageList, accounts = accounts, dryRun = true)
        if (json) {
            echo(Json { prettyPrint = true; encodeDefaults = true }.encodeToString(planReport))
            return
        }
        echo("Pipeline plan (dry-run)")
        for (stage in planReport.stages) {
            echo("-- ${stage.uppercase()} --")
            for (step in planReport.steps.filter { it.stage == stage }) {
                val task = if (step.task.isEmpty()) "" else " (${step.task})"
                val availability = if (step.available) "available" else "planned"
                echo("  [$availability] ${step.tool}$task — ${step.label}")
            }
        }
        val available = planReport.steps.count { it.available }
        val planned = planReport.steps.size - available
        echo("Result: ${planReport.steps.size} steps ($available available, $planned planned) · $accounts accounts")
    }

    private fun printExecution(report: PipelineRunReport) {
        if (!silent) {
            echo("== PIPELINE ==")
            for (stage in report.stages) {
                echo("-- ${stage.uppercase()} --")
                for (step in report.steps.filter { it.stage == stage }) {
                    val seconds = step.durationMs / 1000.0
                    val marker = if (step.status == "PASSED") "OK" else step.status
                    val detail = if (step.detail.isNotBlank()) " · ${step.detail.take(80)}" else ""
                    echo("  [$marker] ${step.label} (${formatSeconds(seconds)}s)$detail")
                }
            }
        }
        val totalSeconds = report.steps.sumOf { it.durationMs } / 1000.0
        val state = if (report.failures == 0) "ALL GREEN" else "${report.failures} STEP(S) IN FAIL"
        echo()
        echo("== PIPELINE: $state · ${report.steps.size} steps · ${formatSeconds(totalSeconds)}s ==")
    }

    private fun formatSeconds(seconds: Double): String {
        val scaled = kotlin.math.round(seconds * 10).toInt()
        return "${scaled / 10}.${scaled % 10}"
    }
}

class PipelineCommand : BasePipelineCommand(name = "pipeline") {
    override fun help(context: Context): String = "Pipeline plan over pre-render, daily and weekly stages."

    override fun stages(): List<String> = listOf("pre-render", "daily")
}

class PipelinePreRenderCommand : BasePipelineCommand(name = "pre-render") {
    override fun help(context: Context): String = "Pre-render stage plan (dry-run)."

    override fun stages(): List<String> = listOf("pre-render")
}

class PipelineDailyCommand : BasePipelineCommand(name = "daily") {
    override fun help(context: Context): String = "Daily stage plan (dry-run)."

    override fun stages(): List<String> = listOf("daily")
}

class PipelineWeeklyCommand : BasePipelineCommand(name = "weekly") {
    override fun help(context: Context): String = "Weekly stage plan (dry-run)."

    override fun stages(): List<String> = listOf("weekly")
}

class PipelineAllCommand : BasePipelineCommand(name = "all") {
    override fun help(context: Context): String = "All stages plan (dry-run)."

    override fun stages(): List<String> = listOf("all")
}

/**
 * Production wiring of the 22 pipeline steps onto the same engine
 * services backing their individual commands.
 */
private object PipelineStepWiring {

    private data class LoadedScript(
        val slug: String,
        val fileName: String,
        val account: String,
        val sha256: String,
        val script: com.rotalex.videostudio.core.domain.Script,
    )

    fun build(payload: Path, legacy: Path?): Map<String, PipelineStepExecutor> {
        val fabrica = payload.resolve("fabrica-guiones")
        val store = FileAccountStore(Workspace.detect().root)
        val wordList = WordListLoader().loadBundled()
        val scripts = loadScripts(fabrica)
        val searchProvider = ProcessSearchProvider()

        fun bibleOf(account: String): HookBibleInput {
            val planner = com.rotalex.videostudio.core.engine.ab.AbHookPlanner(wordList)
            return planner.readLegacyBible(payload, account)
                ?: store.get(account)?.bible?.let { bible ->
                    HookBibleInput(
                        forbiddenPhrases = bible.forbiddenPhrases,
                        avoidedVocab = bible.avoidedVocab,
                        maxWords = bible.maxWords,
                    )
                }
                ?: HookBibleInput()
        }

        val calendarAccounts = try {
            CalendarPlanner.legacyAccounts(payload)
        } catch (error: Exception) {
            null
        } ?: store.list().map { account ->
            com.rotalex.videostudio.core.domain.CalendarAccountInput(
                account = account.id,
                schedule = account.publication?.schedule ?: "",
            )
        }
        val calendarScripts = scripts.map { input ->
            CalendarScriptInput(
                slug = input.slug,
                account = input.account,
                topic = input.script.topic,
                sha256 = input.sha256,
            )
        }

        return mapOf<String, PipelineStepExecutor>(
            "filtro_palabras" to PipelineStepExecutor {
                val filter = WordFilter(wordList)
                var blocking = 0
                var soft = 0
                for (input in scripts) {
                    for (finding in filter.scanScript(input.slug, input.script)) {
                        if (finding.severity == "blocking") blocking++ else soft++
                    }
                }
                StepVerdict(blocking == 0, "$blocking blocking, $soft soft")
            },
            "biblia_estilo" to PipelineStepExecutor {
                val reports = BibleLintService(store).lint(
                    scripts.map { it.slug to it.script },
                )
                val failures = reports.sumOf { it.failures.size }
                StepVerdict(failures == 0, "${reports.size} scripts, $failures failures")
            },
            "anticolision" to PipelineStepExecutor {
                val report = CollisionChecker().check(
                    scripts.map {
                        CollisionScriptInput(it.slug, it.account, it.script)
                    },
                )
                StepVerdict(
                    report.clashes.isEmpty(),
                    "${report.clashes.size} clashes, ${report.warnings.size} warnings",
                )
            },
            "boveda" to PipelineStepExecutor {
                val manualFile = fabrica.resolve("boveda").resolve("manual.yml")
                val manualText = if (Files.isRegularFile(manualFile)) {
                    Files.readString(manualFile)
                } else {
                    null
                }
                val (items, manualFindings) = VaultBuilder().build(
                    scripts.map { VaultScriptInput(it.slug, it.account, it.script) },
                    manualText,
                )
                val accountIds = try {
                    IdentityChecker().readLegacyAccounts(payload)?.map { it.id }
                } catch (error: Exception) {
                    null
                } ?: store.list().map { it.id }
                val (_, findings) = VaultBuilder().plan(accountIds, items, manualFindings, scripts.size)
                val fails = findings.count { it.severity == "FAIL" }
                StepVerdict(fails == 0, "${items.size} pieces, $fails fails")
            },
            "series_plan" to PipelineStepExecutor {
                val report = SeriesPlanner().build(
                    payload,
                    SeriesPlanner().readSeries(payload),
                    scripts.map {
                        SeriesScriptInput(it.slug, it.script.topic, it.sha256)
                    },
                )
                val fails = report.findings.count { it.severity == "FAIL" }
                StepVerdict(fails == 0, "${report.series.size} series, $fails fails")
            },
            "pacing" to PipelineStepExecutor {
                val report = PacingAnalyzer(store).analyzeAll(
                    scripts.map { it.slug to it.script },
                    PacingAnalyzer.wpmByAccount(payload),
                )
                StepVerdict(
                    report.summary.fails == 0,
                    "${report.summary.scripts} scripts, ${report.summary.fails} fails",
                )
            },
            "calendario" to PipelineStepExecutor {
                val monday = CalendarPlanner.nextMonday(
                    java.time.LocalDate.now(java.time.ZoneOffset.ofHours(-3)),
                )
                val report = CalendarPlanner().build(
                    payload,
                    monday,
                    calendarAccounts,
                    calendarScripts,
                    includePublished = true,
                )
                val fails = report.findings.count { it.severity == "FAIL" }
                StepVerdict(fails == 0, "${report.entries.size} entries, $fails fails")
            },
            "qa_audio" to PipelineStepExecutor {
                val report = AudioQaAnalyzer().analyze(legacy ?: Workspace.detect().root)
                StepVerdict(report.fails == 0, "${report.packageCount} packages, ${report.fails} fails")
            },
            "retencion" to PipelineStepExecutor {
                val retentionDir = fabrica.resolve("metricas").resolve("retencion")
                val curves = if (Files.isDirectory(retentionDir)) {
                    Files.list(retentionDir).use { stream ->
                        stream
                            .filter { Files.isRegularFile(it) && it.fileName.toString().endsWith(".csv") }
                            .sorted()
                            .toList()
                            .map { file ->
                                file.fileName.toString().removeSuffix(".csv") to Files.readString(file)
                            }
                    }
                } else {
                    emptyList()
                }
                val beatsBySlug = scripts.associate { it.slug to it.script.beats }
                val report = RetentionAnalyzer().analyzeAll(curves, beatsBySlug)
                StepVerdict(report.summary.fails == 0, "${report.summary.analyzed} analyzed, ${report.summary.fails} fails")
            },
            "doctor" to PipelineStepExecutor {
                val doctorPayload = listOfNotNull(legacy, fabrica)
                    .firstOrNull { Files.isRegularFile(it.resolve("cuentas.yml")) }
                if (doctorPayload == null) {
                    StepVerdict(true, "no legacy reference graph")
                } else {
                    val report = ReferenceDoctor().check(doctorPayload)
                    StepVerdict(
                        report.findings.isEmpty(),
                        "${report.findings.size} findings over ${report.scripts} scripts",
                    )
                }
            },
            "render_gestor" to PipelineStepExecutor {
                val report = RenderGestorChecker().analyze(payload)
                val fails = report.findings.count { it.severity == "FAIL" }
                StepVerdict(fails == 0, "${report.current}/${report.packages} current")
            },
            "tablero" to PipelineStepExecutor {
                val report = BoardBuilder().build(legacy ?: Workspace.detect().root)
                StepVerdict(report.findings.isEmpty(), "${report.findings.size} open failures")
            },
            "tanda_status" to PipelineStepExecutor {
                val report = TandaStatusChecker().check(legacy ?: Workspace.detect().root)
                StepVerdict(report.pending.isEmpty(), "${report.pending.size} pending")
            },
            "radar_temas" to PipelineStepExecutor {
                val radar = TopicRadar(searchProvider)
                val (queries, generales) = radar.readQueries(payload)
                val (ideas, searches) = radar.runQueries(queries, generales)
                StepVerdict(searches > 0, "$searches searches, ${ideas.size} ideas")
            },
            "verifica_datos" to PipelineStepExecutor {
                val verifier = ClaimVerifier(searchProvider)
                var noSource = 0
                var claims = 0
                for (input in scripts) {
                    val results = verifier.verifyScript(input.script)
                    claims += results.size
                    noSource += results.count { it.state == "NO_SOURCE" }
                }
                StepVerdict(noSource == 0, "$claims claims, $noSource without source")
            },
            "enrutador" to PipelineStepExecutor {
                val destinations = scripts.map { input ->
                    val hook = input.script.beats.firstOrNull()?.voice ?: ""
                    ScriptDestination(
                        slug = input.slug,
                        account = input.account,
                        topic = input.script.topic,
                        tokens = com.rotalex.videostudio.core.engine.series.SeriesPlanner
                            .contentTokens("${input.script.topic} $hook").toSet(),
                    )
                }
                val report = IdeaRouter().routePayload(payload, destinations)
                val fails = report.findings.count { it.severity == "FAIL" }
                StepVerdict(fails == 0, "${report.ideas.size} ideas routed, $fails fails")
            },
            "optimizador" to PipelineStepExecutor {
                val report = PublicationOptimizer().analyzePayload(payload)
                StepVerdict(report.summary.fails == 0, "${report.summary.rows} rows, ${report.summary.suggestions} suggestions")
            },
            "dub_planner" to PipelineStepExecutor {
                val report = DubPlanner().analyzePayload(payload, "P50")
                val proposed = report.plan.count { it.proposedLanguages.isNotEmpty() }
                StepVerdict(true, "$proposed slug(s) with proposals")
            },
            "fatiga_formato" to PipelineStepExecutor {
                val analyzer = FormatFatigueAnalyzer()
                when (val read = FormatFatigueAnalyzer.readCalendar(
                    FormatFatigueAnalyzer.calendarFile(payload),
                )) {
                    CalendarRead.Missing -> StepVerdict(false, analyzer.missingCalendarReport().findings.single().detail)
                    CalendarRead.Broken -> StepVerdict(false, analyzer.brokenCalendarReport().findings.single().detail)
                    is CalendarRead.Found -> {
                        val report = analyzer.analyze(
                            read.slots,
                            scripts.associate {
                                it.slug to it.script.style.ifEmpty { it.slug.substringBeforeLast("-", it.slug) }
                            },
                        )
                        StepVerdict(report.summary.fails == 0, "${report.summary.accounts} accounts, ${report.summary.slots} slots")
                    }
                }
            },
            "campanas" to PipelineStepExecutor {
                val planner = CampaignPlanner()
                val (week, _) = planner.anchorWeek(null)
                val plan = CalendarPlanner().build(
                    payload,
                    week,
                    calendarAccounts,
                    calendarScripts,
                    includePublished = true,
                )
                val bios = try {
                    planner.readLegacyBios(payload)
                } catch (error: Exception) {
                    null
                } ?: calendarAccounts.associate { it.account to "" }
                val report = planner.build(
                    week = week,
                    planEntries = plan.entries,
                    bios = bios,
                    series = SeriesPlanner().readSeries(payload),
                    scriptSlugs = scripts.map { it.slug }.toSet(),
                )
                val dir = planner.campaignsDir(payload)
                Files.createDirectories(dir)
                Files.writeString(dir.resolve("$week.md"), planner.renderWeek(report))
                val fails = report.findings.count { it.severity == "FAIL" }
                StepVerdict(fails == 0, "${report.campaigns.size} campaigns, $fails fails")
            },
            "fuentes_vivas" to PipelineStepExecutor {
                val reportesDir = fabrica.resolve("reportes")
                val checker = LiveSourceChecker(
                    com.rotalex.videostudio.core.engine.livesources.JdkHttpFetcher(ranged = true),
                )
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
                StepVerdict(fails == 0, "${report.checkedUrls} urls, $fails fails")
            },
            "handles" to PipelineStepExecutor {
                val bios = try {
                    com.rotalex.videostudio.core.engine.bio.BioPageGenerator().readLegacyBios(payload)
                } catch (error: Exception) {
                    null
                } ?: emptyMap()
                val report = HandleChecker(
                    com.rotalex.videostudio.core.engine.livesources.JdkHttpFetcher(),
                ).check(bios.mapValues { (_, block) -> block.handle ?: "" })
                val fails = report.findings.count { it.severity == "FAIL" }
                StepVerdict(fails == 0, "${report.accounts} handles, $fails fails")
            },
        )
    }

    fun readResumeTools(payload: Path): Set<String> {
        val file = payload.resolve("fabrica-guiones").resolve("reportes").resolve("pipeline.json")
        if (!Files.isRegularFile(file)) return emptySet()
        val report = runCatching {
            Json { ignoreUnknownKeys = true }
                .decodeFromString<PipelineRunReport>(Files.readString(file))
        }.getOrNull() ?: return emptySet()
        return report.steps.filter { it.status == "PASSED" }.map { it.tool }.toSet()
    }

    fun writeReport(payload: Path, report: PipelineRunReport) {
        val dir = payload.resolve("fabrica-guiones").resolve("reportes")
        Files.createDirectories(dir)
        Files.writeString(
            dir.resolve("pipeline.json"),
            Json { prettyPrint = true; encodeDefaults = true }.encodeToString(report) + "\n",
        )
    }

    private fun loadScripts(fabrica: Path): List<LoadedScript> {
        val guionesDir = fabrica.resolve("guiones")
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
            LoadedScript(
                slug = BibleLintService.slugOf(file.fileName.toString()),
                fileName = file.fileName.toString(),
                account = script.account,
                sha256 = ManifestIndex.sha256Hex(file),
                script = script,
            )
        }
    }
}
