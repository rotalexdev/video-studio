package com.rotalex.videostudio.core.engine.manual

import com.rotalex.videostudio.core.domain.ManualFinding
import com.rotalex.videostudio.core.domain.ManualReport
import com.rotalex.videostudio.core.domain.ManualSummary
import com.rotalex.videostudio.core.domain.ManualTool

/**
 * One pipeline step as the manual prints it (stage label, tool name
 * and one-line description, in real pipeline order).
 */
data class ManualPipelineStep(
    val stage: String,
    val tool: String,
    val label: String = "",
)

/**
 * Operations manual generator (legacy T44): the manual is regenerated
 * from the tools themselves — command inventory in, manual out — so
 * the operating instructions never go stale. House rules: every
 * decision tool ends in a gate (`M1-sin-gate`) and every tool carries
 * a summary (`M2-sin-docstring`); infrastructure/reporting commands
 * without a gate are exempt with an explicit reason.
 */
class ManualGenerator {

    fun evaluate(tools: List<ManualTool>): List<ManualFinding> {
        val findings = mutableListOf<ManualFinding>()
        for (tool in tools) {
            val exempt = NO_GATE_OK.keys.any { prefix ->
                tool.name == prefix || tool.name.startsWith("$prefix ")
            }
            if (!tool.hasGate && !exempt) {
                findings += ManualFinding(
                    severity = "FAIL",
                    rule = "M1-sin-gate",
                    detail = "${tool.name}: no --gate — house rule: every tool ends in a gate",
                )
            }
            if (tool.summary.isBlank()) {
                findings += ManualFinding(
                    severity = "FAIL",
                    rule = "M2-sin-docstring",
                    detail = "${tool.name}: no summary — the manual is generated from summaries, document it",
                )
            }
        }
        return findings
    }

    fun report(tools: List<ManualTool>): ManualReport {
        val findings = evaluate(tools)
        val fails = findings.count { it.severity == "FAIL" }
        val sorted = sortTools(tools)
        return ManualReport(
            summary = ManualSummary(
                tools = sorted.size,
                withGate = sorted.count { it.hasGate },
                fails = fails,
                warnings = findings.size - fails,
            ),
            tools = sorted,
            findings = findings,
        )
    }

    /** Legacy inventory order: capability id first (blank last), then name. */
    fun sortTools(tools: List<ManualTool>): List<ManualTool> =
        tools.sortedWith(compareBy<ManualTool> { it.tid.isEmpty() }.thenBy { it.tid }.thenBy { it.name })

    /**
     * Renders the full operations manual markdown. [generatedOn] is
     * the ISO date stamped in the header.
     */
    fun buildManual(
        tools: List<ManualTool>,
        pipelineSteps: List<ManualPipelineStep>,
        generatedOn: String,
    ): String {
        val lines = mutableListOf<String>()
        lines += "# Operations manual — video-studio"
        lines += "(auto-generated $generatedOn by `video-studio manual` — " +
            "DO NOT edit by hand: it regenerates)"
        lines += ""
        lines += "## 1 · Session protocol"
        lines += ""
        lines += "```bash"
        lines += "video-studio doctor            # environment check"
        lines += "video-studio board --gate      # full matrix verification"
        lines += "video-studio pipeline daily --dry-run   # plan pre-render + daily"
        lines += "```"
        lines += ""
        lines += "## 2 · The pipeline (real order, from the planner)"
        lines += ""
        for (stage in STAGE_LABELS) {
            lines += "**${stage.second}**"
            for (step in pipelineSteps.filter { it.stage == stage.first }) {
                val labelSuffix = if (step.label.isNotBlank()) " — ${step.label}" else ""
                lines += "- `${step.tool}`$labelSuffix"
            }
            lines += ""
        }
        lines += "## 3 · Recommended cron"
        lines += ""
        lines += "Daily batch 07:30 ART:"
        lines += ""
        lines += "```"
        lines += "30 7 * * * video-studio pipeline daily"
        lines += "# and the render (per package, via the studio or the CLI render commands)"
        lines += "```"
        lines += ""
        lines += "## 4 · Platform tools"
        lines += ""
        for (tool in sortTools(tools)) {
            val tidSuffix = if (tool.tid.isNotBlank()) " (${tool.tid})" else ""
            lines += "### ${tool.name}$tidSuffix"
            lines += "```"
            lines += "# ${tool.title.ifBlank { tool.name }}"
            lines += "video-studio ${tool.name} --gate"
            val extra = tool.flags.filter { it != "--gate" }
            if (extra.isNotEmpty()) {
                lines += "flags: ${extra.joinToString(" ")}"
            }
            lines += "```"
            lines += ""
        }
        return lines.joinToString("\n")
    }

    companion object {
        /** Pipeline stages in manual order with their display labels. */
        val STAGE_LABELS = listOf(
            "pre-render" to "PRE-RENDER (before producing)",
            "daily" to "DAILY (day summary)",
            "weekly" to "WEEKLY (network, by hand)",
        )

        /**
         * Commands allowed to have no `--gate`, with the explicit
         * reason (the legacy `SIN_GATE_OK` pattern, adapted to the
         * command tree): reporting/infrastructure and interactive
         * surfaces whose exit codes already carry the verdict.
         */
        val NO_GATE_OK: Map<String, String> = mapOf(
            "version" to "prints the version (no decision to gate)",
            "init" to "workspace bootstrap (fails with exit 5 on invalid input)",
            "doctor" to "diagnostics reporter (exit 1 on FAIL checks)",
            "inspect" to "read-only structure dump",
            "config list" to "read-only configuration dump",
            "config get" to "read-only configuration read",
            "config set" to "configuration write (exit 5 on invalid input)",
            "config remove" to "configuration write (exit 5 on invalid input)",
            "account list" to "read-only listing",
            "account show" to "read-only listing",
            "account add" to "mutation with exit 5 on invalid input",
            "account edit" to "mutation with exit 5 on invalid input",
            "account remove" to "mutation with exit 5 on invalid input",
            "account export" to "deterministic bundle writer",
            "account import" to "mutation with validation errors as exit 5/2",
            "account clone" to "mutation with exit 5 on invalid input",
            "status" to "infrastructure reporter (exit 1 on pending scripts)",
            "pipeline" to "plan reporter (exit 5 without accounts)",
            "pipeline pre-render" to "plan reporter (exit 5 without accounts)",
            "pipeline daily" to "plan reporter (exit 5 without accounts)",
            "pipeline weekly" to "plan reporter (exit 5 without accounts)",
            "pipeline all" to "plan reporter (exit 5 without accounts)",
            "audio models" to "read-only catalog listing",
            "audio install" to "installer (exit 5 on invalid input)",
            "audio bench" to "measurement reporter",
            "bench render" to "measurement reporter",
            "voice list" to "read-only listing",
            "voice show" to "read-only listing",
            "serve" to "long-running server surface",
            "studio serve" to "long-running server surface",
            "tui" to "interactive terminal surface",
            "manual" to "this generator (gate evaluates its own inventory)",
            "snapshot" to "gate behavior is built into the default report",
            "remote" to "session operations surface",
            "job" to "job records surface",
            // Execution builders: the verdict travels in the exit code
            // (legacy dub_build precedent), not in a --gate flag.
            "audio tts" to "execution tool (nonzero exit on provider/input failure)",
            "audio doctor" to "diagnostics reporter (exit 1 on FAIL checks)",
            "audio asr" to "execution tool (nonzero exit on failure)",
            "audio align" to "execution tool (nonzero exit on failure)",
            "audio procedural" to "execution tool (nonzero exit on invalid input)",
            "voice test" to "measurement tool (nonzero exit on failure)",
            "voice probe" to "live probe (exit 3 on rate limit, 1 out of band)",
            "dub build" to "builder T10 with nonzero exit on invalid input (legacy exemption)",
            "skills check" to "read-only sync reporter (no decision to gate)",
            "radar metrics" to "metrics reporter (exit 1 without data)",
            "verify sources" to "live-network reporter (exit 1 on dead sources)",
            "radar topics" to "discovery reporter (exit 1 only on zero searches)",
            "verify handles" to "live-network reporter (exit 1 on missing handles)",
            "skills restore" to "sync utility (nonzero exit on invalid input)",
            "package bundle" to "packaging utility (nonzero exit on failure)",
            "render plan" to "execution tool (nonzero exit on invalid input)",
            "render theme" to "execution tool (nonzero exit on invalid input)",
            "render frames" to "execution tool (nonzero exit on generation failure)",
            "render video" to "execution tool (nonzero exit on render failure)",
            "render status" to "status reporter (nonzero exit on failed renders)",
            "captions build" to "builder (nonzero exit on invalid input)",
            "publish kit" to "builder (nonzero exit on invalid input)",
            "covers build" to "builder (nonzero exit on invalid input)",
            "posters build" to "builder (nonzero exit on invalid input)",
        )
    }
}
