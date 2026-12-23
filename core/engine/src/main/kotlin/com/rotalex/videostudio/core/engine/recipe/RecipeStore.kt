package com.rotalex.videostudio.core.engine.recipe

import com.rotalex.videostudio.core.domain.VideoRecipe
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.util.UUID

/** Typed outcome of reading one stored recipe: never a fabricated empty recipe. */
sealed interface RecipeRead {
    data class Found(
        val recipe: VideoRecipe,
    ) : RecipeRead

    data object Missing : RecipeRead

    data class Corrupt(
        val detail: String,
    ) : RecipeRead
}

/** Thrown when a stored recipe cannot be trusted (corrupt JSON or unsupported schema). */
class RecipeCorruptException(
    message: String,
    cause: Throwable? = null,
) : Exception(message, cause)

/**
 * File-backed recipe store: `recipe.json` beside each package
 * `manifest.json` under `fabrica-guiones/salidas/<folder>/`.
 * Writes are atomic (temp file + move in the same directory);
 * reads tolerate unknown fields for forward compatibility.
 * The join key everywhere is `(account, slug)`.
 */
class RecipeStore(
    private val salidasDir: Path,
) {
    private companion object {
        const val TEMP_SUFFIX_LENGTH: Int = 8
    }

    private val json =
        Json {
            prettyPrint = true
            encodeDefaults = true
            ignoreUnknownKeys = true
        }

    /** Atomically writes [recipe] as `recipe.json` inside [packageDir]. */
    fun save(
        recipe: VideoRecipe,
        packageDir: Path,
    ) {
        Files.createDirectories(packageDir)
        val target = packageDir.resolve("recipe.json")
        val temp = packageDir.resolve("recipe.json.${UUID.randomUUID().toString().take(TEMP_SUFFIX_LENGTH)}.tmp")
        Files.writeString(temp, json.encodeToString(recipe) + "\n")
        runCatching {
            Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
        }.onFailure { error ->
            if (error !is AtomicMoveNotSupportedException) throw error
            Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING)
        }
    }

    /** Reads the recipe stored in [packageDir], if any. */
    fun readIn(packageDir: Path): RecipeRead {
        val file = packageDir.resolve("recipe.json")
        val readResult = runCatching { Files.readString(file) }
        return when {
            !Files.isRegularFile(file) -> RecipeRead.Missing
            readResult.isFailure ->
                RecipeRead.Corrupt("unreadable recipe: ${readResult.exceptionOrNull()?.message}")
            else -> decodeRecipe(readResult.getOrThrow())
        }
    }

    private fun decodeRecipe(text: String): RecipeRead {
        val decoded = runCatching { json.decodeFromString<VideoRecipe>(text) }
        val recipe = decoded.getOrNull()
        return when {
            recipe != null && recipe.schemaVersion == VideoRecipe.SCHEMA_VERSION ->
                RecipeRead.Found(recipe)
            recipe != null ->
                RecipeRead.Corrupt("unsupported recipe schemaVersion: ${recipe.schemaVersion}")
            else ->
                RecipeRead.Corrupt(decoded.exceptionOrNull()?.message ?: "unreadable recipe")
        }
    }

    /**
     * Every stored recipe sorted by `(account, slug)`. Throws
     * [RecipeCorruptException] on the first corrupt recipe —
     * a list that silently skips unreadable recipes would lie
     * about the workspace contents.
     */
    fun listAll(): List<VideoRecipe> {
        if (!Files.isDirectory(salidasDir)) return emptyList()
        val dirs =
            Files.list(salidasDir).use { stream ->
                stream
                    .filter { Files.isDirectory(it) }
                    .sorted()
                    .toList()
            }
        return dirs
            .mapNotNull { dir ->
                when (val read = readIn(dir)) {
                    is RecipeRead.Found -> read.recipe
                    RecipeRead.Missing -> null
                    is RecipeRead.Corrupt ->
                        throw RecipeCorruptException("corrupt recipe in ${dir.fileName}: ${read.detail}")
                }
            }.sortedWith(compareBy<VideoRecipe> { it.account }.thenBy { it.slug })
    }

    /** Finds one recipe by its `(account, slug)` join key. */
    fun find(
        account: String,
        slug: String,
    ): RecipeRead {
        val recipes =
            try {
                listAll()
            } catch (error: RecipeCorruptException) {
                return RecipeRead.Corrupt(error.message.orEmpty())
            }
        val found = recipes.firstOrNull { it.account == account && it.slug == slug }
        return found?.let { RecipeRead.Found(it) } ?: RecipeRead.Missing
    }

    /** Every recipe carrying [slug], across accounts. */
    fun findBySlug(slug: String): List<VideoRecipe> = listAll().filter { it.slug == slug }
}
