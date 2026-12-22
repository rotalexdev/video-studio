package com.rotalex.videostudio.cli

import com.github.ajalt.clikt.core.CliktCommand
import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.core.ProgramResult
import com.github.ajalt.clikt.parameters.options.flag
import com.github.ajalt.clikt.parameters.options.help
import com.github.ajalt.clikt.parameters.options.option
import com.github.ajalt.clikt.parameters.types.int
import com.github.ajalt.clikt.parameters.types.path
import com.rotalex.videostudio.core.data.Workspace
import com.rotalex.videostudio.core.engine.snapshot.SnapshotException
import com.rotalex.videostudio.core.engine.snapshot.SnapshotManager
import java.nio.file.Files
import java.time.LocalDate
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * `snapshot` (T37) — package snapshot / rollback. Actions mirror the
 * legacy tool: `--crear <slug|todos> [--con-render]`, `--listar`,
 * `--restaurar <zip> [--slug <dest>]`, `--purgar <n>`. With no action
 * it evaluates the S0/S1/S2 gate over the existing snapshots.
 * `--gate` exits 1 on any FAIL finding.
 */
class SnapshotCommand : CliktCommand(name = "snapshot") {
    override fun help(context: Context): String = "Deterministic package snapshots with rollback (T37)."

    private val legacy by option("--legacy").path()
    private val crear by option("--crear")
        .help("Create a snapshot for one slug, or 'todos' for every package")
    private val conRender by option("--con-render").flag().help("Include render outputs in the snapshot.")
    private val listar by option("--listar").flag().help("List snapshots.")
    private val restaurar by option("--restaurar").path().help("Path of the snapshot to restore.")
    private val slugDest by option("--slug").help("With --restaurar: restore under this slug")
    private val purgar by option("--purgar").int()
        .help("Keep only the last N snapshots per slug")
    private val gate by option("--gate").flag()
    private val json by option("--json").flag()

    override fun run() {
        val payload = legacy ?: Workspace.detect().root
        val manager = SnapshotManager()
        val today = LocalDate.now()

        val restorePath = restaurar
        if (restorePath != null) {
            try {
                val (dir, files) = manager.restore(payload, restorePath, slugDest)
                echo("[ok] restored ${restorePath.fileName} -> ${dir.fileName}/ ($files files)")
            } catch (error: SnapshotException) {
                echo("[error] ${error.message}")
                throw ProgramResult(5)
            }
            return
        }

        val crearSlug = crear
        if (crearSlug != null) {
            val slugs = if (crearSlug == "todos") manager.packageSlugs(payload) else listOf(crearSlug)
            for (slug in slugs) {
                try {
                    val (zip, entries) = manager.create(payload, slug, today, conRender)
                    echo("[ok] ${zip.fileName}: $entries files, ${Files.size(zip) / 1024} KB")
                } catch (error: SnapshotException) {
                    echo("[error] ${error.message}")
                    throw ProgramResult(5)
                }
            }
        }

        val keep = purgar
        if (keep != null) {
            for (deleted in manager.purge(payload, keep)) {
                echo("[purge] ${deleted.fileName}")
            }
        }

        if (listar) {
            for (info in manager.list(payload)) {
                echo("  ${if (info.ok) "OK " else "BROKEN"}  ${info.name}  ${info.sizeKb} KB  ${info.detail}")
            }
        }

        val report = manager.gate(payload)
        if (json) {
            echo(Json { prettyPrint = true; encodeDefaults = true }.encodeToString(report))
        } else {
            val fails = report.findings.count { it.severity == "FAIL" }
            echo("# snapshot (T37) — package snapshots")
            echo()
            echo(
                "Packages: ${report.packages} · snapshots: ${report.snapshots} · " +
                    "FAIL: $fails · AVISO: ${report.findings.size - fails}",
            )
            echo()
            if (report.findings.isNotEmpty()) {
                for (finding in report.findings) {
                    echo("- [${finding.severity}] ${finding.rule}: ${finding.detail}")
                }
            } else {
                echo("Every package has a healthy snapshot.")
            }
        }

        if (gate) {
            val fails = report.findings.count { it.severity == "FAIL" }
            if (fails > 0) {
                echo()
                echo("GATE snapshot: $fails FAIL")
                throw ProgramResult(1)
            }
            echo()
            echo("GATE snapshot: OK (${report.findings.size} warnings)")
        }
    }
}
