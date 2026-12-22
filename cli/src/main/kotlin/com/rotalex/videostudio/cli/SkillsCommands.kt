package com.rotalex.videostudio.cli

import com.github.ajalt.clikt.core.CliktCommand
import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.core.ProgramResult
import com.github.ajalt.clikt.core.subcommands
import com.github.ajalt.clikt.parameters.options.flag
import com.github.ajalt.clikt.parameters.options.help
import com.github.ajalt.clikt.parameters.options.option
import com.github.ajalt.clikt.parameters.types.path
import com.rotalex.videostudio.core.data.Workspace
import com.rotalex.videostudio.core.domain.SkillsReport
import com.rotalex.videostudio.core.engine.skills.SkillsSync
import java.nio.file.Files
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** `skills` command group (legacy check_zips / restore_skills home). */
class SkillsCommand : CliktCommand(name = "skills") {
    override fun help(context: Context): String = "Check and restore skill bundles: check and restore."

    override fun run() = Unit
}

fun skillsCommand(): SkillsCommand =
    SkillsCommand().subcommands(SkillsCheckCommand(), SkillsRestoreCommand())

/** `package` command group (legacy armar_zip home). */
class PackageCommand : CliktCommand(name = "package") {
    override fun help(context: Context): String = "Build the todo-en-uno package bundle."

    override fun run() = Unit
}

fun packageCommand(): PackageCommand = PackageCommand().subcommands(PackageBundleCommand())

private const val DIFF_PREVIEW = 12

/**
 * `skills check` — compares every `download/<skill>.zip` against
 * `skills/<skill>/` by content hash and reports the drift.
 */
class SkillsCheckCommand : CliktCommand(name = "check") {
    override fun help(context: Context): String = "Compare skill zips against skills/ dirs by hash (T21 utilities)."

    private val legacy by option("--legacy").path()
    private val json by option("--json").flag()

    override fun run() {
        val payload = legacy ?: Workspace.detect().root
        val sync = SkillsSync()
        val (paired, skipped) = sync.pairedSkills(payload)
        val diffs = paired.map { name ->
            sync.compare(
                name,
                sync.downloadDir(payload).resolve("$name.zip"),
                sync.skillsDir(payload).resolve(name),
            )
        }

        if (json) {
            echo(
                Json { prettyPrint = true; encodeDefaults = true }
                    .encodeToString(SkillsReport(diffs = diffs, skipped = skipped)),
            )
            return
        }
        for (name in skipped) {
            echo("== $name.zip: no skills/$name dir (skip)")
        }
        for (diff in diffs) {
            echo(
                "== ${diff.name}.zip vs skills/${diff.name}/: " +
                    "${diff.onlyInZip.size + diff.different.size + diff.identical} in zip, " +
                    "${diff.onlyInDir.size + diff.different.size + diff.identical} in dir, " +
                    "${diff.identical} identical",
            )
            fun preview(label: String, paths: List<String>) {
                for (path in paths.take(DIFF_PREVIEW)) {
                    echo("   $label $path")
                }
                if (paths.size > DIFF_PREVIEW) {
                    echo("   ... +${paths.size - DIFF_PREVIEW} $label more")
                }
            }
            preview("ONLY_IN_ZIP", diff.onlyInZip)
            preview("ONLY_IN_DIR", diff.onlyInDir)
            preview("DIFFERENT", diff.different)
            if (diff.inSync) {
                echo("   IN SYNC")
            }
        }
    }
}

/**
 * `skills restore` — rewrites out-of-sync `skills/<name>/` dirs
 * from their authoritative zips (idempotent). `--check` reports
 * only; `--build <name>` re-packages a skill dir into its zip
 * first (fixed timestamps, preserved entry order).
 */
class SkillsRestoreCommand : CliktCommand(name = "restore") {
    override fun help(context: Context): String = "Restore skills/ dirs from authoritative zips (T21 utilities)."

    private val legacy by option("--legacy").path()
    private val checkOnly by option("--check").flag()
    private val buildName by option("--build")
        .help("Re-package skills/<name>/ into download/<name>.zip first")

    override fun run() {
        val payload = legacy ?: Workspace.detect().root
        val sync = SkillsSync()
        val skillsDir = sync.skillsDir(payload)
        val downloadDir = sync.downloadDir(payload)

        val build = buildName
        if (build != null) {
            val skillDir = skillsDir.resolve(build)
            if (!Files.isDirectory(skillDir)) {
                echo("[build] skills/$build/ does not exist")
                throw ProgramResult(5)
            }
            val zipPath = downloadDir.resolve("$build.zip")
            val entries = sync.buildZip(build, skillDir, zipPath)
            echo("[build] $zipPath (${Files.size(zipPath) / 1024} KB, $entries files, fixed 2026-01-01 timestamps)")
        }

        val (paired, skipped) = sync.pairedSkills(payload)
        echo("${"skill".padEnd(14)} ${"state".padEnd(28)} action")
        var touched = 0
        for (name in skipped) {
            echo("${name.padEnd(14)} ${"no skills/ dir".padEnd(28)} skip")
        }
        for (name in paired) {
            val zipPath = downloadDir.resolve("$name.zip")
            val skillDir = skillsDir.resolve(name)
            val diff = sync.compare(name, zipPath, skillDir)
            if (diff.inSync) {
                echo("${name.padEnd(14)} ${"in sync".padEnd(28)} -")
                continue
            }
            val staleCount = diff.onlyInDir.size + diff.different.size
            val missingCount = diff.onlyInZip.size + diff.different.size
            val verb = if (checkOnly) "(check)" else "RESTORED"
            echo("${name.padEnd(14)} ${"$staleCount stale/different, $missingCount missing".padEnd(28)} $verb")
            if (!checkOnly) {
                sync.restore(name, zipPath, skillDir)
                touched++
            }
        }
        if (!checkOnly) {
            echo()
            echo("$touched skill(s) restored from zips.")
        }
    }
}

/**
 * `package bundle` — builds the todo-en-uno zip of the payload
 * (LEEME first, legacy roots, legacy exclusions, CRC-verified).
 */
class PackageBundleCommand : CliktCommand(name = "bundle") {
    override fun help(context: Context): String = "Build the deterministic todo-en-uno payload zip with exclusions."

    private val legacy by option("--legacy").path()
    private val json by option("--json").flag()

    override fun run() {
        val payload = legacy ?: Workspace.detect().root
        val report = SkillsSync().buildBundle(payload)

        if (json) {
            echo(Json { prettyPrint = true; encodeDefaults = true }.encodeToString(report))
            return
        }
        val rawMb = report.totalBytes / 1_000_000.0
        echo("${report.entries} files, ${formatMb(rawMb)} MB raw")
        echo("OK: ${report.file} — ${report.entries} entries, CRC intact")
        for ((section, count) in report.sections) {
            echo("  ${section.padEnd(22)} $count files")
        }
    }

    private fun formatMb(value: Double): String {
        val scaled = kotlin.math.round(value * 10).toInt()
        return "${scaled / 10}.${scaled % 10}"
    }
}
