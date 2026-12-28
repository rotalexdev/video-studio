package com.rotalex.videostudio.cli

import com.github.ajalt.clikt.core.CliktCommand
import com.github.ajalt.clikt.core.CoreCliktCommand
import com.rotalex.videostudio.core.domain.ManualTool

/**
 * Builds the operations-manual inventory from the live command tree:
 * leaf names and long flags come from Clikt registration itself, so
 * the manual cannot drift from the CLI surface; titles, summaries
 * and capability ids are the curated documentation layer.
 */
object ManualInventory {
    fun build(root: CliktCommand): List<ManualTool> {
        val out = mutableListOf<ManualTool>()

        fun walk(
            command: CoreCliktCommand,
            prefix: String,
        ) {
            val path =
                if (prefix.isEmpty()) {
                    command.commandName
                } else {
                    "$prefix ${command.commandName}"
                }
            val children = command.registeredSubcommands()
            // The pipeline root is both a runnable command and a group.
            if (children.isEmpty() || path == DUAL_COMMANDS) {
                out += leaf(path, command)
            }
            for (child in children) {
                walk(child, path)
            }
        }
        for (child in root.registeredSubcommands()) {
            walk(child, "")
        }
        return out
    }

    private fun leaf(
        path: String,
        command: CoreCliktCommand,
    ): ManualTool {
        val flags =
            command
                .registeredOptions()
                .flatMap { it.names }
                .filter { it.startsWith("--") && it != "--help" }
                .distinct()
                .sorted()
        val summary = SUMMARIES[path] ?: ""
        return ManualTool(
            name = path,
            tid = TIDS[path] ?: "",
            title = summary.ifBlank { path },
            summary = summary,
            flags = flags,
            hasGate = "--gate" in flags,
        )
    }

    private const val DUAL_COMMANDS = "pipeline"

    private val TIDS =
        mapOf(
            "pacing" to "T39",
            "calendar" to "T23",
            "retention" to "T27",
            "usage" to "T45",
            "series" to "T16",
            "snapshot" to "T37",
            "format fatigue" to "T43",
            "identity" to "T17",
            "playbook" to "T24",
            "optimize" to "T35",
            "manual" to "T44",
            "campaign" to "T42",
            "radar route" to "T33",
            "radar metrics" to "T9",
            "radar topics" to "T11",
            "script ab" to "T26",
            "script collision" to "T15",
            "script adapt" to "T32",
            "vault" to "T21",
            "bio" to "T25",
            "broll" to "T19",
            "mediakit" to "T38",
            "verify claims" to "T12",
            "verify sources" to "T40",
            "verify handles" to "T41",
            "dub plan" to "T36",
            "dub build" to "T10",
            "board" to "T22",
            "doctor" to "T34",
            "bible lint" to "T14",
            "script lint" to "T13",
            "qa audio" to "T28",
            "voice test" to "T18",
            "voice check" to "T18",
            "voice probe" to "T18",
            "covers build" to "T31",
            "captions build" to "T30",
            "publish kit" to "T8",
            "render status" to "T29",
            "render gestor" to "T29",
        )

    private val SUMMARIES =
        mapOf(
            "version" to "Print the application version.",
            "init" to "Initialize a workspace (zero accounts, or legacy import).",
            "doctor" to "Environment diagnostics D1-D8 with exit-coded checks.",
            "inspect" to "Dump the detected workspace structure.",
            "config list" to "List configuration values.",
            "config get" to "Read one configuration value.",
            "config set" to "Write one configuration value.",
            "config remove" to "Remove one configuration value.",
            "account list" to "List accounts.",
            "account show" to "Show one account bundle.",
            "account add" to "Create an account.",
            "account edit" to "Edit account fields.",
            "account remove" to "Delete an account.",
            "account validate" to "Validate an account bundle against its bible.",
            "account export" to "Export an account bundle (deterministic zip).",
            "account import" to "Import an account bundle or a legacy payload.",
            "account clone" to "Clone an account under a new id.",
            "script validate" to "Validate a script against its guionstyle.",
            "script lint" to "Word-filter and bible lint over scripts or captions.",
            "bible lint" to "Lint scripts against their account bibles (T14).",
            "board" to "The 9-block matrix board with open-failure findings (T22).",
            "status" to "Tanda status: up-to-date vs pending scripts by sha.",
            "pacing" to "Pre-render retention-risk analysis, rules P1-P5 (T39).",
            "calendar" to "Publication calendar over sha-ready packages (T23).",
            "format fatigue" to "Format repetition detector over the visible plan (T43).",
            "retention" to "Per-beat retention drop analysis from platform curves (T27).",
            "usage" to "Platform usage stock tracker measured from disk (T45).",
            "series" to "Series plan with disk-derived episode states and G1-G5 gates (T16).",
            "snapshot" to "Deterministic package snapshots with rollback (T37).",
            "identity" to "Per-account identity sheets and C1-C5 consistency check (T17).",
            "playbook" to "Per-account comment playbooks with templates and golden rules (T24).",
            "optimize" to "Publication optimizer: hashtag and hour suggestions from metrics (T35).",
            "manual" to "This regenerating operations manual (T44).",
            "campaign" to "Weekly campaigns over the calendar plan with bio CTA (T42).",
            "radar route" to "Route radar ideas to series episodes or script reinforcements (T33).",
            "radar metrics" to "Metrics radar: per-slug performance scores and recommendations (T9).",
            "radar topics" to "Topic radar: ranked ideas and raw briefs per account (T11).",
            "script ab" to "A/B hook variant experiments from matrix hooks, T13/T14-checked (T26).",
            "script collision" to "Pairwise topic-collision report over the script corpus (T15).",
            "script adapt" to "Cross-account adaptation drafts with destination-bible review (T32).",
            "vault" to "Validated-material vault: reuse check for hooks, CTAs and claims (T21).",
            "bio" to "Self-contained link-in-bio page per account (T25).",
            "broll" to "Deterministic b-roll bank suggestions and coverage (T19).",
            "mediakit" to "Deterministic one-page media kit PDF per account (T38).",
            "verify claims" to "Corroborate numeric claims against web sources (T12).",
            "verify sources" to "Live-source link-rot probe over verification reports (T40).",
            "verify handles" to "Planned-handle availability probe per platform (T41).",
            "dub plan" to "Dub planner: which slugs to dub into which languages (T36).",
            "dub build" to "Assemble a dub script from a reviewed translation JSON (T10).",
            "skills check" to "Compare skill zips against skills/ dirs by hash (T21 utilities).",
            "skills restore" to "Restore skills/ dirs from authoritative zips, or re-package one (T21 utilities).",
            "package bundle" to "Build the deterministic todo-en-uno payload zip with exclusions.",
            "pipeline" to "Pipeline plan over pre-render, daily and weekly stages.",
            "pipeline pre-render" to "Pre-render stage plan (dry-run).",
            "pipeline daily" to "Daily stage plan (dry-run).",
            "pipeline weekly" to "Weekly stage plan (dry-run).",
            "pipeline all" to "All stages plan (dry-run).",
            "audio models" to "List the curated audio model catalog.",
            "audio tts" to "Synthesize speech through a configured provider.",
            "audio doctor" to "Audio subsystem diagnostics.",
            "audio install" to "Install audio.cpp models.",
            "audio asr" to "Transcribe audio (ASR).",
            "audio bench" to "Benchmark audio providers locally.",
            "audio align" to "Word-level alignment with forced alignment.",
            "audio procedural" to "Synthesize a deterministic seeded procedural music/SFX WAV bed (offline).",
            "qa audio" to "Audio QA: silence, clipping, levels (T28).",
            "voice list" to "List voice profiles.",
            "voice show" to "Show one voice profile.",
            "voice test" to "Voice fingerprint test via TTS+ASR (T18).",
            "voice check" to "Per-account voice fingerprint consistency V1-V4 (T18).",
            "voice probe" to "Live fingerprint probe: synthesis duration band and ASR round-trip (T18).",
            "render plan" to "Plan render chunks for a script.",
            "render theme" to "Resolve theme tokens for a script/account.",
            "render frames" to "Render still frames through fast-compose.",
            "render video" to "Render the final video through ffmpeg.",
            "render status" to "Resumable render status of a package (T29).",
            "render gestor" to "Per-package render currency states vs manifest timeline (T29b).",
            "captions build" to "Build per-beat captions (ASS/SRT/VTT) (T30).",
            "publish kit" to "Deterministic publishing kit zip (T8).",
            "covers build" to "Build 1080x1920 covers (T31).",
            "posters build" to "Build posters.",
            "serve" to "Serve the studio backend.",
            "studio serve" to "Serve the studio backend (studio group).",
            "tui" to "Terminal dashboard (Mosaic, with Mordant fallback).",
            "recipe build" to "Build a recipe by slug or --all; --gate exits 1 on conflicts.",
            "recipe show" to "Show the stored recipe; --gate exits 1 if incomplete.",
            "recipe list" to "List stored recipes; --gate exits 1 when none are stored.",
            "learn evaluate" to "Evaluate recipes against metrics; --gate exits 1 without proposals.",
            "bench render" to "Benchmark the render pipeline; writes JSON and long CSV reports.",
            "remote colab new" to "Create a Colab session.",
            "remote colab exec" to "Execute a command in a Colab session.",
            "remote colab upload" to "Upload files to a Colab session.",
            "remote colab download" to "Download results from a Colab session.",
            "remote colab stop" to "Stop a Colab session.",
            "remote colab status" to "Report Colab session status.",
            "remote colab usage" to "Report Colab quota usage.",
            "remote colab run" to "Run a render job on Colab end to end.",
            "job list" to "List persisted job records.",
            "job show" to "Show one job record.",
            "job logs" to "Show one job log.",
            "job cancel" to "Cancel a persisted job record.",
        )
}
