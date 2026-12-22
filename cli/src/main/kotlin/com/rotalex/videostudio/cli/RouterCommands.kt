package com.rotalex.videostudio.cli

import com.github.ajalt.clikt.core.CliktCommand
import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.core.ProgramResult
import com.github.ajalt.clikt.core.subcommands
import com.github.ajalt.clikt.parameters.options.default
import com.github.ajalt.clikt.parameters.options.flag
import com.github.ajalt.clikt.parameters.options.help
import com.github.ajalt.clikt.parameters.options.option
import com.github.ajalt.clikt.parameters.types.double
import com.github.ajalt.clikt.parameters.types.path
import com.rotalex.videostudio.core.data.Workspace
import com.rotalex.videostudio.core.engine.identity.IdentityChecker
import com.rotalex.videostudio.core.engine.radar.MetricsRadar
import com.rotalex.videostudio.core.engine.topics.TopicRadar
import com.rotalex.videostudio.core.engine.verify.ProcessSearchProvider
import java.time.LocalDate
import com.rotalex.videostudio.core.engine.router.IdeaRouter
import com.rotalex.videostudio.core.engine.router.ScriptDestination
import com.rotalex.videostudio.core.engine.script.BibleLintService
import com.rotalex.videostudio.core.engine.script.LegacyScriptReader
import com.rotalex.videostudio.core.engine.series.SeriesPlanner
import java.nio.file.Files
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** `radar` command group (legacy T33 home; T9/T11 metrics land as siblings). */
class RadarCommand : CliktCommand(name = "radar") {
    override fun help(context: Context): String = "Radar: route ideas, metrics and topics."

    override fun run() = Unit
}

fun radarCommand(): RadarCommand =
    RadarCommand().subcommands(RadarRouteCommand(), RadarMetricsCommand(), RadarTopicsCommand())

/**
 * `radar route` (T33) — routes the latest radar snapshot ideas to
 * series episodes, script reinforcements or the brief pool. Proposes
 * only: it never edits series or scripts. `--gate` exits 1 on FAIL
 * findings (missing/broken radar snapshot, broken series files).
 */
class RadarRouteCommand : CliktCommand(name = "route") {
    override fun help(context: Context): String = "Route radar ideas to series episodes or script reinforcements (T33)."

    private val legacy by option("--legacy").path()
    private val epThreshold by option("--ep-threshold").double()
        .default(IdeaRouter.DEFAULT_EP_THRESHOLD)
    private val refThreshold by option("--ref-threshold").double()
        .default(IdeaRouter.DEFAULT_REF_THRESHOLD)
        .help("Reference threshold value.")
    private val gate by option("--gate").flag()
    private val json by option("--json").flag()

    override fun run() {
        val payload = legacy ?: Workspace.detect().root
        val guionesDir = payload.resolve("fabrica-guiones").resolve("guiones")
        val scriptDestinations = if (Files.isDirectory(guionesDir)) {
            val reader = LegacyScriptReader()
            val files = Files.list(guionesDir).use { stream ->
                stream
                    .filter { Files.isRegularFile(it) }
                    .filter { it.fileName.toString().startsWith("guion") && it.fileName.toString().endsWith(".yaml") }
                    .sorted()
                    .toList()
            }
            files.mapNotNull { file ->
                val script = runCatching { reader.read(file) }.getOrNull()
                    ?: return@mapNotNull null
                val hook = script.beats.firstOrNull()?.voice ?: ""
                ScriptDestination(
                    slug = BibleLintService.slugOf(file.fileName.toString()),
                    account = script.account,
                    topic = script.topic,
                    tokens = SeriesPlanner.contentTokens("${script.topic} $hook").toSet(),
                )
            }
        } else {
            emptyList()
        }

        val report = IdeaRouter().routePayload(
            payloadRoot = payload,
            scriptInputs = scriptDestinations,
            epThreshold = epThreshold,
            refThreshold = refThreshold,
        )
        val fails = report.findings.count { it.severity == "FAIL" }

        if (json) {
            echo(Json { prettyPrint = true; encodeDefaults = true }.encodeToString(report))
        } else {
            echo("# router (T33) — idea routing")
            echo()
            echo(
                "Snapshot: ${report.snapshot ?: "(none)"} · ideas: ${report.ideas.size} · " +
                    "EP: ${report.epCount} · reinforcement: ${report.reinforcementCount} · " +
                    "pool: ${report.poolCount}",
            )
            echo()
            echo("**-> EP**")
            for (idea in report.ideas.filter { it.destinationType == "ep" }) {
                echo(
                    "- \"${idea.title}\" -> EP${idea.episodeN} of \"${idea.seriesName}\" " +
                        "(${idea.account}, score ${idea.score})",
                )
                idea.note?.let { note -> echo("  note: $note") }
            }
            echo()
            echo("**-> REINFORCEMENT**")
            for (idea in report.ideas.filter { it.destinationType == "reinforcement" }) {
                echo("- \"${idea.title}\" -> reinforces ${idea.slug} (${idea.account}, score ${idea.score})")
            }
            echo()
            echo("**-> POOL** (${report.poolCount} — pool for new briefs)")
            for (idea in report.ideas.filter { it.destinationType == "pool" }) {
                echo("- \"${idea.title}\" (${idea.host})")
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
                echo("GATE router: $fails FAIL")
                throw ProgramResult(1)
            }
            echo()
            echo("GATE router: OK (${report.findings.size} warnings)")
        }
    }
}

/**
 * `radar metrics` (T9) — performance radar over `metricas.csv`:
 * per-slug scores, format×account combos and next-batch
 * recommendations. `--init` creates the CSV template when absent;
 * `--demo` runs the synthetic selftest in a temp dir (never touches
 * real data). Missing/empty metrics exit 1 with guidance.
 */
class RadarMetricsCommand : CliktCommand(name = "metrics") {
    override fun help(context: Context): String = "Metrics radar: per-slug performance scores and recommendations (T9)."

    private val legacy by option("--legacy").path()
    private val init by option("--init").flag()
    private val demo by option("--demo").flag()
    private val json by option("--json").flag()

    override fun run() {
        val payload = legacy ?: Workspace.detect().root
        val metricsDir = payload.resolve("fabrica-guiones").resolve("metricas")
        val csvFile = metricsDir.resolve("metricas.csv")
        val radar = MetricsRadar()

        if (demo) {
            runDemo(radar)
            return
        }
        if (init) {
            Files.createDirectories(metricsDir)
            if (Files.isRegularFile(csvFile)) {
                echo("[ok] template already exists: $csvFile")
            } else {
                val template = (MetricsRadar.TEMPLATE_NOTE + MetricsRadar.TEMPLATE_HEADER.joinToString(","))
                    .joinToString("\n") + "\n"
                Files.writeString(csvFile, template)
                echo("[ok] template created: $csvFile")
            }
            return
        }

        if (!Files.isRegularFile(csvFile)) {
            echo("[no data] $csvFile does not exist — run first: video-studio radar metrics --init")
            throw ProgramResult(1)
        }
        val rows = radar.parseRows(Files.readString(csvFile))
        if (rows.isEmpty()) {
            echo(
                "[no data] $csvFile has no loaded rows yet — export the platform metrics " +
                    "and fill the template",
            )
            throw ProgramResult(1)
        }
        val report = radar.buildReport(rows)
        if (json) {
            echo(Json { prettyPrint = true; encodeDefaults = true }.encodeToString(report))
            return
        }
        for (score in report.slugs) {
            echo(
                "  ${score.slug.padEnd(24)} score=${score.score.toString().padStart(10)} " +
                    "views=${score.views.toString().padStart(7)} ret=${score.avgRetentionPct}%",
            )
        }
        for (recommendation in report.recommendations) {
            echo(" - $recommendation")
        }
        echo()
        echo("[ok] ${report.rows} rows")
    }

    private fun runDemo(radar: MetricsRadar) {
        val demoDir = Files.createTempDirectory("radar-demo")
        val csvFile = demoDir.resolve("metricas.csv")
        val header = MetricsRadar.TEMPLATE_HEADER.joinToString(",")
        val body = MetricsRadar.DEMO_ROWS.joinToString("\n") { row ->
            listOf(
                row.date, row.slug, row.platform, row.views.toString(), row.likes.toString(),
                row.comments.toString(), row.shares.toString(), row.retentionPct.toString(), row.source,
            ).joinToString(",")
        }
        Files.writeString(csvFile, "$header\n$body\n")
        val report = radar.buildReport(radar.parseRows(Files.readString(csvFile)))
        val outFile = demoDir.resolve("radar-report.json")
        Files.writeString(
            outFile,
            Json { prettyPrint = true; encodeDefaults = true }.encodeToString(report) + "\n",
        )
        echo("[demo] synthetic data in $demoDir — not real metrics")
        for (score in report.slugs) {
            echo(
                "  ${score.slug.padEnd(24)} score=${score.score.toString().padStart(10)} " +
                    "views=${score.views.toString().padStart(7)} ret=${score.avgRetentionPct}%",
            )
        }
        echo(
            "  combos: " + report.combos.joinToString(" | ") { combo ->
                "${combo.format} × ${combo.account}=${combo.score.toInt()}"
            },
        )
        echo("  recommendations:")
        for (recommendation in report.recommendations) {
            echo("   - $recommendation")
        }
        val topSlug = report.slugs.firstOrNull()?.slug
        val topCombo = report.combos.firstOrNull().let { combo ->
            if (combo == null) null else "${combo.format} × ${combo.account}"
        }
        if (topSlug != "myth-tear-feroz" ||
            topCombo != "myth-tear × mentalidad_feroz" ||
            report.rows != MetricsRadar.DEMO_ROWS.size ||
            !Files.isRegularFile(outFile)
        ) {
            echo("== RADAR SELFTEST FAILED ==")
            throw ProgramResult(1)
        }
        echo()
        echo("== RADAR SELFTEST OK (synthetic data in temp dir, nothing in the payload touched) ==")
    }
}

/**
 * `radar topics` (T11) — runs the editable query catalogue through
 * web search, ranks with hook heuristics, dedupes and writes the
 * dated snapshot (`<date>_radar.md` + `<date>_resultados.json`)
 * with raw briefs per account. `--regenerar` rebuilds today's
 * report from the cached snapshot without searching.
 */
class RadarTopicsCommand : CliktCommand(name = "topics") {
    override fun help(context: Context): String = "Topic radar: ranked ideas and raw briefs per account (T11)."

    private val legacy by option("--legacy").path()
    private val sinBriefs by option("--sin-briefs").flag().help("Skip the raw briefs per account.")
    private val regenerar by option("--regenerar").flag().help("Rebuild today's report from cache.")
    private val gate by option("--gate").flag()
    private val json by option("--json").flag()

    override fun run() {
        val payload = legacy ?: Workspace.detect().root
        val radarDir = payload.resolve("fabrica-guiones").resolve("radar")
        val today = LocalDate.now().toString()
        val radar = TopicRadar(ProcessSearchProvider())

        val (ideas, searches) = if (regenerar) {
            val cache = radarDir.resolve("${today}_resultados.json")
            if (!Files.isRegularFile(cache)) {
                echo("[error] $cache does not exist — run without --regenerar first")
                throw ProgramResult(5)
            }
            try {
                radar.readCachedIdeas(cache)
            } catch (error: Exception) {
                echo("[error] could not read cache: ${error.message}")
                throw ProgramResult(5)
            }
        } else {
            val (queriesByAccount, generales) = try {
                radar.readQueries(payload)
            } catch (error: IllegalArgumentException) {
                echo(error.message)
                throw ProgramResult(5)
            }
            radar.runQueries(queriesByAccount, generales)
        }

        val (queriesByAccount, _) = try {
            radar.readQueries(payload)
        } catch (error: Exception) {
            emptyMap<String, List<String>>() to emptyList()
        }
        val personalities = try {
            IdentityChecker().readLegacyAccounts(payload)
                ?.associate { it.id to it.personality }
                ?: emptyMap()
        } catch (error: Exception) {
            emptyMap()
        }

        val markdown = radar.renderReport(
            dateIso = today,
            ideas = ideas,
            searches = searches,
            queriesByAccount = queriesByAccount,
            personalities = personalities,
            includeBriefs = !sinBriefs,
        )
        Files.createDirectories(radarDir)
        val outMd = radarDir.resolve("${today}_radar.md")
        val outJson = radarDir.resolve("${today}_resultados.json")
        Files.writeString(outMd, markdown + "\n")

        val report = com.rotalex.videostudio.core.domain.RadarTopicsReport(
            date = today,
            searches = searches,
            ideas = ideas.take(60),
        )
        Files.writeString(
            outJson,
            Json { prettyPrint = true; encodeDefaults = true }.encodeToString(report) + "\n",
        )

        if (json) {
            echo(Json { prettyPrint = true; encodeDefaults = true }.encodeToString(report))
        } else {
            echo("== RADAR $today: $searches searches -> ${ideas.size} unique ideas ==")
            for (idea in ideas.take(10)) {
                echo(
                    "  ${idea.score.toString().padStart(3)} ${idea.account.padEnd(18)} " +
                        idea.title.take(72),
                )
            }
            echo("[ok] $outMd")
        }

        if (gate) {
            if (searches == 0 && !regenerar) {
                echo("GATE radar_temas: FAIL (0 searches — network down or broken queries)")
                throw ProgramResult(1)
            }
            if (ideas.isEmpty()) {
                echo("GATE radar_temas: OK (0 ideas — quiet niche; not breakage)")
            } else {
                echo("GATE radar_temas: OK (${ideas.size} ideas, $searches searches)")
            }
        }
    }
}
