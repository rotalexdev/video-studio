package com.rotalex.videostudio.cli

import com.github.ajalt.clikt.core.CliktCommand
import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.core.ProgramResult
import com.github.ajalt.clikt.parameters.options.flag
import com.github.ajalt.clikt.parameters.options.option
import com.github.ajalt.clikt.parameters.types.path
import com.rotalex.videostudio.core.accounts.FileAccountStore
import com.rotalex.videostudio.core.domain.AccountBundle
import com.rotalex.videostudio.core.domain.LegacyImportResult
import java.nio.file.Files
import java.nio.file.Path

/**
 * Creates a workspace in the current directory.
 *
 * The workspace is the `accounts/` directory the rest of the CLI detects. With
 * `--legacy <path>` it also imports the legacy `fabrica-guiones` payload; the
 * import is validated before any account is written.
 */
class InitCommand : CliktCommand(name = "init") {
    override fun help(context: Context): String = "Initialize a workspace (zero accounts, or legacy import)."

    private val legacy by option("--legacy").path()
    private val force by option("--force").flag()

    override fun run() {
        val legacyPath = legacy
        if (force && legacyPath == null) {
            echo("--force requires --legacy <path>")
            throw ProgramResult(2)
        }

        val root = Path.of("").toAbsolutePath().normalize()
        val result = try {
            WorkspaceInitializer.initialize(root, legacyPath, force)
        } catch (error: IllegalArgumentException) {
            echo(error.message)
            throw ProgramResult(5)
        }

        if (result.alreadyInitialized) {
            echo("already initialized: ${result.root}")
        } else {
            echo("initialized: ${result.root}")
        }
        echo("accounts: ${result.accounts.size}")
        result.accounts.forEach { echo("imported: ${it.account.id}") }
        result.warnings.forEach { echo("warning: $it") }
    }
}

internal data class InitResult(
    val root: Path,
    val alreadyInitialized: Boolean,
    val accounts: List<AccountBundle>,
    val warnings: List<String>,
)

internal object WorkspaceInitializer {
    fun initialize(root: Path, legacy: Path?, force: Boolean): InitResult {
        val normalized = root.toAbsolutePath().normalize()
        val accountsDir = normalized.resolve("accounts")
        val alreadyInitialized = Files.isDirectory(accountsDir)
        Files.createDirectories(accountsDir)

        val imported = legacy?.let {
            FileAccountStore(normalized).importLegacy(it, force)
        } ?: LegacyImportResult(accounts = emptyList())

        return InitResult(
            root = normalized,
            alreadyInitialized = alreadyInitialized,
            accounts = imported.accounts,
            warnings = imported.warnings,
        )
    }
}
