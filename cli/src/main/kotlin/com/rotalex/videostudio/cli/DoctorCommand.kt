package com.rotalex.videostudio.cli

import com.github.ajalt.clikt.core.CliktCommand
import com.github.ajalt.clikt.parameters.options.flag
import com.github.ajalt.clikt.parameters.options.option
import com.rotalex.videostudio.core.accounts.FileAccountStore
import com.rotalex.videostudio.core.data.Workspace
import java.nio.file.Files
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
data class DoctorReport(
    val tool: String = "video-studio",
    val version: String = "0.1.0",
    val java: String = System.getProperty("java.version"),
    val os: String = System.getProperty("os.name"),
    val arch: String = System.getProperty("os.arch"),
    val workspace: String,
    val accounts: Int,
    val accountsConfigured: Boolean,
    val checks: Map<String, String>,
)

class DoctorCommand : CliktCommand(name = "doctor") {
    private val json by option("--json").flag()

    override fun run() {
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
        )

        if (json) {
            echo(Json { prettyPrint = true; encodeDefaults = true }.encodeToString(report))
            return
        }

        echo("video-studio ${report.version}")
        echo("java: ${report.java} (${report.os}/${report.arch})")
        echo("workspace: ${report.workspace}")
        echo("accounts: ${report.accounts}")
        report.checks.forEach { (key, value) -> echo("$key: $value") }
        if (accounts.isEmpty()) {
            echo("No accounts configured. Use `init`, `account add <id>`, `account import <file.zip>`, or `account import --legacy <path>`.")
        }
    }
}
