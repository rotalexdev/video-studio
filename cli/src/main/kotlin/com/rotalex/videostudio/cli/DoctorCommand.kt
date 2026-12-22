package com.rotalex.videostudio.cli

import com.github.ajalt.clikt.core.CliktCommand
import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.core.ProgramResult
import com.github.ajalt.clikt.parameters.options.flag
import com.github.ajalt.clikt.parameters.options.option
import com.github.ajalt.clikt.parameters.types.path
import com.rotalex.videostudio.core.accounts.FileAccountStore
import com.rotalex.videostudio.core.data.Workspace
import com.rotalex.videostudio.core.domain.DoctorFinding
import com.rotalex.videostudio.core.engine.doctor.ReferenceDoctor
import java.nio.file.Files
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
data class DoctorReport(
    val tool: String = "video-studio",
    val version: String = AppVersion.VERSION,
    val java: String = System.getProperty("java.version"),
    val os: String = System.getProperty("os.name"),
    val arch: String = System.getProperty("os.arch"),
    val workspace: String,
    val accounts: Int,
    val accountsConfigured: Boolean,
    val checks: Map<String, String>,
    val referenceFindings: List<DoctorFinding> = emptyList(),
    val legacyScripts: Int = 0,
    val legacyAccounts: Int = 0,
)

class DoctorCommand : CliktCommand(name = "doctor") {
    override fun help(context: Context): String = "Environment diagnostics D1-D8 with exit-coded checks."

    private val json by option("--json").flag()
    private val gate by option("--gate").flag()
    private val legacy by option("--legacy").path()

    override fun run() {
        val referenceReport = legacy?.let { legacyPath ->
            try {
                ReferenceDoctor().check(legacyPath)
            } catch (error: IllegalArgumentException) {
                echo(error.message)
                throw ProgramResult(5)
            }
        }
        val workspace = Workspace.detect()
        val accounts = FileAccountStore(workspace.root).list()
        val checks = linkedMapOf(
            "java" to if (Runtime.version().feature() >= 17) "ok" else "fail",
            "workspace" to if (Files.isDirectory(workspace.root)) "ok" else "fail",
            "accounts_dir" to if (Files.isDirectory(workspace.accountsDir)) "ok" else "warn",
            "accounts" to if (accounts.isEmpty()) "warn" else "ok",
        )
        val report = DoctorReport(
            workspace = workspace.root.toString(),
            accounts = accounts.size,
            accountsConfigured = accounts.isNotEmpty(),
            checks = checks,
            referenceFindings = referenceReport?.findings.orEmpty(),
            legacyScripts = referenceReport?.scripts ?: 0,
            legacyAccounts = referenceReport?.accounts ?: 0,
        )

        if (json) {
            echo(Json { prettyPrint = true; encodeDefaults = true }.encodeToString(report))
        } else {
            echo("video-studio ${report.version}")
            echo("java: ${report.java} (${report.os}/${report.arch})")
            echo("workspace: ${report.workspace}")
            echo("accounts: ${report.accounts}")
            report.checks.forEach { (key, value) -> echo("$key: $value") }
            if (accounts.isEmpty()) {
                echo("No accounts configured. Use `init`, `account add <id>`, `account import <file.zip>`, or `account import --legacy <path>`.")
            }
            if (referenceReport != null) {
                if (referenceReport.findings.isEmpty()) {
                    echo("Reference graph is consistent.")
                } else {
                    for (finding in referenceReport.findings) {
                        echo("FAIL ${finding.rule} — ${finding.detail}")
                    }
                    echo("FAIL: ${referenceReport.findings.size} · WARN: 0")
                }
            }
        }

        if (gate && referenceReport != null && referenceReport.findings.isNotEmpty()) {
            throw ProgramResult(1)
        }
    }
}
