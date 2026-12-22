package com.rotalex.videostudio.cli

import com.github.ajalt.clikt.core.CliktCommand
import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.core.ProgramResult
import com.github.ajalt.clikt.parameters.arguments.argument
import com.github.ajalt.clikt.parameters.arguments.optional
import com.github.ajalt.clikt.parameters.options.flag
import com.github.ajalt.clikt.parameters.options.help
import com.github.ajalt.clikt.parameters.options.option
import com.github.ajalt.clikt.parameters.options.required
import com.github.ajalt.clikt.parameters.types.path
import com.rotalex.videostudio.core.accounts.FileAccountStore
import com.rotalex.videostudio.core.data.Workspace
import com.rotalex.videostudio.core.domain.Account
import com.rotalex.videostudio.core.domain.AccountBundle
import com.rotalex.videostudio.core.domain.Band
import com.rotalex.videostudio.core.domain.Recipe
import com.rotalex.videostudio.core.domain.StyleBible
import java.nio.file.Files
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

class AccountCommand : CliktCommand(name = "account") {
    override fun help(context: Context): String = "Manage account bundles."

    override fun run() = Unit
}

class AccountListCommand : CliktCommand(name = "list") {
    override fun help(context: Context): String = "List accounts."

    private val json by option("--json").flag()

    override fun run() {
        val accounts = FileAccountStore(Workspace.detect().root).list()
        if (json) {
            echo(Json { prettyPrint = true }.encodeToString(accounts))
            return
        }
        if (accounts.isEmpty()) {
            echo("No accounts configured. Use `account add <id>`, `account import <file.zip>`, or `account import --legacy <path>`.")
            return
        }
        accounts.forEach { echo("${it.id}\t${it.label}\t${it.status.name.lowercase()}") }
    }
}

class AccountShowCommand : CliktCommand(name = "show") {
    override fun help(context: Context): String = "Show one account bundle."

    private val id by argument("id")
    private val json by option("--json").flag()

    override fun run() {
        val store = FileAccountStore(Workspace.detect().root)
        val bundle = try {
            store.get(id)
        } catch (error: IllegalArgumentException) {
            echo(error.message)
            throw ProgramResult(5)
        } ?: run {
            echo("Account not found: $id")
            throw ProgramResult(5)
        }

        if (json) {
            echo(Json { prettyPrint = true }.encodeToString(bundle))
            return
        }
        echo("id: ${bundle.account.id}")
        echo("label: ${bundle.account.label}")
        echo("seed: ${bundle.account.seed}")
        echo("variant: ${bundle.account.variant}")
        echo("voice: ${bundle.account.voiceId}")
        echo("status: ${bundle.account.status.name.lowercase()}")
        echo("bible: ${bundle.bible.name}")
        echo("series: ${bundle.series.size}")
    }
}

class AccountAddCommand : CliktCommand(name = "add") {
    override fun help(context: Context): String = "Create an account."

    private val id by argument("id")
    private val label by option("--label").help("Account label.")
    private val seed by option("--seed").help("Account seed color (hex, e.g. #112233).")
    private val voice by option("--voice").help("Voice profile name.")
    private val recipe by option("--recipe").help("Account recipe name.")
    private val band by option("--band").help("Account band name.")
    private val force by option("--force").flag()

    override fun run() {
        val workspace = Workspace.detect()
        val store = FileAccountStore(workspace.root)
        val account = Account(
            id = id,
            label = label ?: id,
            seed = seed ?: "#000000",
            variant = "neutral",
            voiceId = voice ?: "em_alex",
            recipe = Recipe(name = recipe ?: "default"),
            band = Band(style = band ?: "percusion"),
        )
        val bundle = AccountBundle(
            account = account,
            bible = StyleBible(account = id, name = account.label),
        )
        try {
            if (force && store.get(id) != null) {
                store.update(id, bundle)
            } else {
                store.create(bundle)
            }
        } catch (error: IllegalArgumentException) {
            echo(error.message)
            throw ProgramResult(5)
        }
        echo("account: $id")
        echo("path: ${workspace.accountsDir.resolve(id)}")
    }
}

class AccountEditCommand : CliktCommand(name = "edit") {
    override fun help(context: Context): String = "Edit account fields."

    private val id by argument("id")
    private val label by option("--label").help("Account label.")
    private val seed by option("--seed").help("Account seed color (hex, e.g. #112233).")
    private val voice by option("--voice").help("Voice profile name.")
    private val recipe by option("--recipe").help("Account recipe name.")
    private val band by option("--band").help("Account band name.")

    override fun run() {
        val store = FileAccountStore(Workspace.detect().root)
        val existing = try {
            store.get(id)
        } catch (error: IllegalArgumentException) {
            echo(error.message)
            throw ProgramResult(5)
        } ?: run {
            echo("Account not found: $id")
            throw ProgramResult(5)
        }

        val account = existing.account.copy(
            label = label ?: existing.account.label,
            seed = seed ?: existing.account.seed,
            voiceId = voice ?: existing.account.voiceId,
            recipe = existing.account.recipe.copy(name = recipe ?: existing.account.recipe.name),
            band = existing.account.band.copy(style = band ?: existing.account.band.style),
        )
        val updated = existing.copy(
            account = account,
            bible = existing.bible.copy(
                account = id,
                name = label ?: existing.bible.name,
            ),
        )
        try {
            store.update(id, updated)
        } catch (error: IllegalArgumentException) {
            echo(error.message)
            throw ProgramResult(5)
        }
        echo("account: $id")
    }
}

class AccountRemoveCommand : CliktCommand(name = "remove") {
    override fun help(context: Context): String = "Delete an account."

    private val id by argument("id")

    override fun run() {
        val store = FileAccountStore(Workspace.detect().root)
        try {
            store.delete(id)
        } catch (error: IllegalArgumentException) {
            echo(error.message)
            throw ProgramResult(5)
        }
        echo("removed: $id")
    }
}

class AccountValidateCommand : CliktCommand(name = "validate") {
    override fun help(context: Context): String = "Validate an account bundle against its bible."

    private val id by argument("id")
    private val gate by option("--gate").flag()

    override fun run() {
        val store = FileAccountStore(Workspace.detect().root)
        val bundle = try {
            store.get(id)
        } catch (error: IllegalArgumentException) {
            echo(error.message)
            throw ProgramResult(5)
        } ?: run {
            echo("Account not found: $id")
            throw ProgramResult(5)
        }

        val validation = store.validate(bundle)
        validation.errors.forEach { echo("error: $it") }
        validation.warnings.forEach { echo("warning: $it") }
        echo(if (validation.valid) "valid" else "invalid")
        if (gate && !validation.valid) {
            throw ProgramResult(1)
        }
    }
}

class AccountExportCommand : CliktCommand(name = "export") {
    override fun help(context: Context): String = "Export an account bundle (deterministic zip)."

    private val id by argument("id")
    private val out by option("--out").path().required()

    override fun run() {
        val store = FileAccountStore(Workspace.detect().root)
        val bytes = try {
            store.exportBundle(id)
        } catch (error: IllegalArgumentException) {
            echo(error.message)
            throw ProgramResult(5)
        }
        out.toAbsolutePath().parent?.let { Files.createDirectories(it) }
        Files.write(out, bytes)
        echo("exported: ${out.toAbsolutePath()}")
    }
}

class AccountImportCommand : CliktCommand(name = "import") {
    override fun help(context: Context): String = "Import an account bundle or a legacy payload."

    private val file by argument("file").path().optional()
    private val legacy by option("--legacy").path()
    private val force by option("--force").flag()

    override fun run() {
        val store = FileAccountStore(Workspace.detect().root)
        val legacyPath = legacy
        if (legacyPath != null) {
            val result = try {
                store.importLegacy(legacyPath, force)
            } catch (error: IllegalArgumentException) {
                echo(error.message)
                throw ProgramResult(5)
            }
            result.accounts.forEach { echo("imported: ${it.account.id}") }
            result.warnings.forEach { echo("warning: $it") }
            return
        }

        val source = file ?: run {
            echo("Provide a bundle file or --legacy <path>")
            throw ProgramResult(2)
        }
        if (!Files.isRegularFile(source)) {
            echo("File not found: $source")
            throw ProgramResult(5)
        }
        val bundle = try {
            store.importBundle(Files.readAllBytes(source), force)
        } catch (error: IllegalArgumentException) {
            echo(error.message)
            throw ProgramResult(5)
        }
        echo("imported: ${bundle.account.id}")
    }
}

class AccountCloneCommand : CliktCommand(name = "clone") {
    override fun help(context: Context): String = "Clone an account under a new id."

    private val source by argument("source")
    private val newId by option("--new-id").required().help("New account id.")

    override fun run() {
        val store = FileAccountStore(Workspace.detect().root)
        val existing = try {
            store.get(source)
        } catch (error: IllegalArgumentException) {
            echo(error.message)
            throw ProgramResult(5)
        } ?: run {
            echo("Account not found: $source")
            throw ProgramResult(5)
        }

        val bundle = existing.copy(
            account = existing.account.copy(id = newId),
            bible = existing.bible.copy(account = newId),
            series = existing.series.map { it.copy(account = newId) },
        )
        try {
            store.create(bundle)
        } catch (error: IllegalArgumentException) {
            echo(error.message)
            throw ProgramResult(5)
        }
        echo("cloned: $source -> $newId")
    }
}
