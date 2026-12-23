package com.rotalex.videostudio.cli

import com.github.ajalt.clikt.core.CliktCommand
import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.core.ProgramResult
import com.github.ajalt.clikt.parameters.arguments.argument
import com.github.ajalt.clikt.parameters.arguments.optional
import com.github.ajalt.clikt.parameters.options.flag
import com.github.ajalt.clikt.parameters.options.option
import com.rotalex.videostudio.core.data.Workspace
import com.rotalex.videostudio.core.domain.VideoRecipe
import com.rotalex.videostudio.core.engine.manifest.ManifestEntry
import com.rotalex.videostudio.core.engine.manifest.ManifestIndex
import com.rotalex.videostudio.core.engine.recipe.RecipeBuildReport
import com.rotalex.videostudio.core.engine.recipe.RecipeBuilder
import com.rotalex.videostudio.core.engine.recipe.RecipeCorruptException
import com.rotalex.videostudio.core.engine.recipe.RecipeStore
import com.rotalex.videostudio.core.engine.script.BibleLintService
import com.rotalex.videostudio.core.engine.script.LegacyScriptReader
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.nio.file.Files
import java.nio.file.Path

private const val EXIT_ERROR: Int = 5

class RecipeCommand : CliktCommand(name = "recipe") {
    override fun help(context: Context): String = "Per-video recipes built from scripts and package manifests."

    override fun run() = Unit
}

/**
 * `recipe build [<slug>] [--all]` — builds `recipe.json` beside
 * each package manifest from the typed script plus the parsed
 * manifest. Script values win on conflict; every conflict is
 * reported. `--gate` exits 1 when any conflict was reported.
 */
class RecipeBuildCommand(
    private val workspaceRoot: () -> Path = { Workspace.detect().root },
) : CliktCommand(name = "build") {
    override fun help(context: Context): String = "Build a recipe by slug or --all; --gate exits 1 on conflicts."

    private val slug by argument("slug").optional()
    private val all by option("--all").flag()
    private val gate by option("--gate").flag()
    private val json by option("--json").flag()

    override fun run() {
        val payload = workspaceRoot()
        val entries = ManifestIndex.scan(payload)
        val targets =
            when {
                slug != null -> entries.filter { BibleLintService.slugOf(it.folder) == slug }
                all -> entries
                else -> {
                    echo("recipe build needs a slug or --all")
                    throw ProgramResult(EXIT_ERROR)
                }
            }
        if (slug != null && targets.isEmpty()) {
            echo("[error] package not found for slug $slug")
            throw ProgramResult(EXIT_ERROR)
        }
        val report = buildAll(payload, targets, singleSlug = slug != null)
        if (json) {
            echo(
                Json {
                    prettyPrint = true
                    encodeDefaults = true
                }.encodeToString(report),
            )
        } else {
            report.conflicts.forEach { echo("conflict: $it") }
            echo(
                "Result: ${report.built.size} built, ${report.skipped.size} skipped, " +
                    "${report.conflicts.size} conflicts",
            )
        }
        if (gate && report.conflicts.isNotEmpty()) {
            throw ProgramResult(1)
        }
    }

    private fun buildAll(
        payload: Path,
        targets: List<ManifestEntry>,
        singleSlug: Boolean,
    ): RecipeBuildReport {
        val salidasDir = payload.resolve("fabrica-guiones").resolve("salidas")
        val store = RecipeStore(salidasDir)
        val built = mutableListOf<VideoRecipe>()
        val skipped = mutableListOf<String>()
        val conflicts = mutableListOf<String>()
        for (entry in targets) {
            val script = readEntryScript(payload, entry)
            if (script == null) {
                if (singleSlug) {
                    echo("[error] script for slug $slug could not be read")
                    throw ProgramResult(EXIT_ERROR)
                }
                skipped += entry.folder
                continue
            }
            val result =
                RecipeBuilder.build(
                    script = script,
                    entry = entry,
                    slug = BibleLintService.slugOf(entry.folder),
                    engineVersion = AppVersion.VERSION,
                    createdAt = System.currentTimeMillis(),
                )
            store.save(result.recipe, salidasDir.resolve(entry.folder))
            built += result.recipe
            conflicts += result.conflicts
            if (!json) {
                echo("[ok] recipe built: ${entry.folder} -> recipe.json")
            }
        }
        return RecipeBuildReport(built = built, skipped = skipped, conflicts = conflicts)
    }

    private fun readEntryScript(
        payload: Path,
        entry: ManifestEntry,
    ) = if (entry.scriptFile.isBlank()) {
        null
    } else {
        val guionesDir = payload.resolve("fabrica-guiones").resolve("guiones")
        val scriptPath = guionesDir.resolve(entry.scriptFile).normalize()
        if (!scriptPath.startsWith(guionesDir.normalize()) || !Files.isRegularFile(scriptPath)) {
            null
        } else {
            runCatching { LegacyScriptReader().read(scriptPath) }.getOrNull()
        }
    }
}

/** `recipe show <slug>` — prints the stored recipe of one package. */
class RecipeShowCommand(
    private val workspaceRoot: () -> Path = { Workspace.detect().root },
) : CliktCommand(name = "show") {
    override fun help(context: Context): String = "Show the stored recipe; --gate exits 1 if incomplete."

    private val slug by argument("slug")
    private val gate by option("--gate").flag()
    private val json by option("--json").flag()

    override fun run() {
        val payload = workspaceRoot()
        val store = RecipeStore(payload.resolve("fabrica-guiones").resolve("salidas"))
        val matches =
            try {
                store.findBySlug(slug)
            } catch (error: RecipeCorruptException) {
                echo(error.message)
                throw ProgramResult(EXIT_ERROR)
            }
        val recipe =
            when {
                matches.isEmpty() -> {
                    echo("Recipe not found: $slug")
                    throw ProgramResult(EXIT_ERROR)
                }
                matches.size > 1 -> {
                    val accounts = matches.joinToString(", ") { it.account }
                    echo("Ambiguous slug $slug: recipes exist for accounts [$accounts]; use recipe list")
                    throw ProgramResult(EXIT_ERROR)
                }
                else -> matches.single()
            }
        if (json) {
            echo(
                Json {
                    prettyPrint = true
                    encodeDefaults = true
                }.encodeToString(recipe),
            )
        } else {
            echo("recipe: ${recipe.account}/${recipe.slug}")
            echo("style: ${recipe.style} · topic: ${recipe.topic}")
            echo("hook: ${recipe.hookText ?: "(none)"}")
            echo("duration: ${recipe.durationS ?: "(unknown)"}s · voice: ${recipe.voiceId ?: "(unknown)"}")
            echo("beats: ${recipe.beats.size} · engine: ${recipe.engineVersion}")
        }
        if (gate && (recipe.hookText == null || recipe.voiceId == null)) {
            throw ProgramResult(1)
        }
    }
}

/** `recipe list` — every stored recipe, sorted by account and slug. */
class RecipeListCommand(
    private val workspaceRoot: () -> Path = { Workspace.detect().root },
) : CliktCommand(name = "list") {
    override fun help(context: Context): String = "List stored recipes; --gate exits 1 when none are stored."

    private val gate by option("--gate").flag()
    private val json by option("--json").flag()

    override fun run() {
        val payload = workspaceRoot()
        val store = RecipeStore(payload.resolve("fabrica-guiones").resolve("salidas"))
        val recipes =
            try {
                store.listAll()
            } catch (error: RecipeCorruptException) {
                echo(error.message)
                throw ProgramResult(EXIT_ERROR)
            }
        if (json) {
            echo(
                Json {
                    prettyPrint = true
                    encodeDefaults = true
                }.encodeToString(recipes),
            )
        } else if (recipes.isEmpty()) {
            echo("No recipes stored. Run: video-studio recipe build --all")
        } else {
            recipes.forEach { recipe ->
                echo("${recipe.account}/${recipe.slug} — ${recipe.style} — ${recipe.topic}")
            }
        }
        if (gate && recipes.isEmpty()) {
            throw ProgramResult(1)
        }
    }
}
