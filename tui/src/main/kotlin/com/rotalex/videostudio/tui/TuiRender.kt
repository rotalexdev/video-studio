package com.rotalex.videostudio.tui

import com.github.ajalt.mordant.terminal.Terminal
import java.util.Locale

/**
 * The shared line rendering of a snapshot.
 *
 * Both the Mosaic screen and the plain fallback render exactly these
 * lines, so the two surfaces never diverge.
 */
fun tuiLines(snapshot: TuiSnapshot): List<String> = buildList {
    add("Video Studio — TUI")
    add("Workspace: ${snapshot.workspaceRoot}")
    add("")
    add("== Pipeline / Board ==")
    val board = snapshot.board
    if (board == null) {
        add("  (board unavailable)")
    } else {
        add(
            "Matrix: ${board.accounts} accounts · ${board.scripts} scripts · " +
                "${board.currentPackages} with current package",
        )
        if (board.withoutPackage.isNotEmpty()) {
            add("- Without package: ${board.withoutPackage.joinToString(", ")}")
        }
        for ((tool, fails) in board.protection.entries.sortedBy { it.key }) {
            add("Protection $tool: ${if (fails == 0) "OK" else "$fails FAIL"}")
        }
        if (board.findings.isEmpty()) {
            add("No open failures.")
        } else {
            for (finding in board.findings) {
                add("FAIL ${finding.rule} — ${finding.detail}")
            }
        }
    }
    snapshot.tanda?.let { tanda ->
        add("Tanda: ${tanda.upToDate} up to date · ${tanda.pending} pending")
        for (warning in tanda.warnings) {
            add("  WARNING: $warning")
        }
    }
    add("")
    add("== Jobs ==")
    if (snapshot.jobs.isEmpty()) {
        add("  (none)")
    } else {
        for (job in snapshot.jobs) {
            val session = job.session?.let { "  session=$it" } ?: ""
            add("  ${job.id}  ${job.state}  ${job.target}$session")
        }
    }
    add("")
    add("== Audio hardware ==")
    val hardware = snapshot.hardware
    if (hardware == null) {
        add("  (hardware unavailable)")
    } else {
        val ram = String.format(Locale.ROOT, "%.1f", hardware.ramGb)
        add("  ${hardware.os} ${hardware.arch} · ${hardware.cpuCores} cores · $ram GB RAM")
        if (hardware.devices.isEmpty()) {
            add("  Devices: (none listed)")
        } else {
            add("  Devices: ${hardware.devices.joinToString(", ")}")
        }
    }
    add("")
    add("== Gate alerts ==")
    if (snapshot.gateAlerts.isEmpty()) {
        add("  (none)")
    } else {
        for (alert in snapshot.gateAlerts) {
            add("  ALERT $alert")
        }
    }
    add("")
    add("== Accounts ==")
    if (snapshot.accounts.isEmpty()) {
        add("  (no accounts yet — create one with: account add ID)")
        add("  (import one with: account import FILE.zip)")
    } else {
        for (account in snapshot.accounts) {
            add("  ${account.id}  ${account.label}  [${account.status}]")
        }
    }
    add("")
    add("== Actions ==")
    for (action in snapshot.actions) {
        val marker = if (action.enabled) "[x]" else "[ ]"
        add("  $marker ${action.label} — ${action.detail}")
    }
    if (snapshot.errors.isNotEmpty()) {
        add("")
        add("== Errors ==")
        for (error in snapshot.errors) {
            add("  ERROR $error")
        }
    }
}

/** The plain-text rendering used by the Mordant fallback and by tests. */
fun renderTuiPlain(snapshot: TuiSnapshot): String = tuiLines(snapshot).joinToString("\n")

/** Prints the plain rendering through Mordant (`--no-tui` / non-TTY path). */
fun printTuiPlain(snapshot: TuiSnapshot, terminal: Terminal = Terminal()) {
    terminal.println(renderTuiPlain(snapshot))
}
