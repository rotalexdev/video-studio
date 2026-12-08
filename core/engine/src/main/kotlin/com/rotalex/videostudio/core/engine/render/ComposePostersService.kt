package com.rotalex.videostudio.core.engine.render

import com.rotalex.videostudio.core.domain.FrameChunk
import com.rotalex.videostudio.core.domain.PosterKind
import com.rotalex.videostudio.core.domain.PosterResult
import com.rotalex.videostudio.core.domain.Script
import com.rotalex.videostudio.core.domain.ThemeTokens
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.util.Locale

/**
 * Exports posters through the fast-compose engine: generates the
 * preview source of each template (see [PosterSourceGenerator]),
 * renders it with the binary via [FastComposeRunner] at density 4,
 * and renames the single PNG to its canonical file name. A missing
 * binary surfaces as `IllegalStateException` from the runner — it is
 * never silently replaced by another renderer.
 */
class ComposePostersService(
    private val runner: FastComposeRunner,
    private val generator: PosterSourceGenerator = PosterSourceGenerator(),
) {

    fun renderKind(
        kind: PosterKind,
        fields: Map<String, String>,
        paletteRoles: Map<String, String>,
        outDir: Path,
    ): PosterResult {
        val source = generator.generate(kind, fields, paletteRoles)
        val workDir = outDir.resolve(".poster-src").resolve(kind.fileName.removeSuffix(".png"))
        Files.createDirectories(workDir)
        val sourceFile = workDir.resolve("Poster.kt")
        Files.writeString(sourceFile, source)
        val renderDir = workDir.resolve("render")
        val size = if (kind == PosterKind.QUOTE_POSTER) "270x270" else "270x480"
        val cardSourcesDir = outDir.resolve(".poster-src").resolve("sources")
        val sourceRoots = if (CardSources.extractTo(cardSourcesDir)) {
            listOf(cardSourcesDir)
        } else {
            emptyList()
        }
        val result = runner.render(
            framesFile = sourceFile,
            outputDir = renderDir,
            chunk = FrameChunk(index = 0, startFrame = 0, frameCount = 1),
            density = 4,
            size = size,
            sourceRoots = sourceRoots,
        )
        val pngName = result.files.firstOrNull()
            ?: throw IllegalStateException("fast-compose produced no PNG for ${kind.fileName}")
        val target = outDir.resolve(kind.fileName)
        Files.createDirectories(outDir)
        Files.copy(renderDir.resolve(pngName), target, StandardCopyOption.REPLACE_EXISTING)
        return PosterResult(kind = kind, path = target.toString(), width = result.width, height = result.height)
    }

    fun buildAll(script: Script, theme: ThemeTokens, outDir: Path): List<PosterResult> {
        requireBeats(script)
        val roles = ThemeTokensLoader.posterRoles(theme)
        return POSTER_KINDS.map { kind ->
            renderKind(kind, fieldsFor(kind, script, theme), roles, outDir)
        }
    }

    fun buildCovers(script: Script, theme: ThemeTokens, outDir: Path): List<PosterResult> {
        requireBeats(script)
        val roles = ThemeTokensLoader.posterRoles(theme)
        return COVER_KINDS.map { kind ->
            renderKind(kind, fieldsFor(kind, script, theme), roles, outDir)
        }
    }

    fun fieldsFor(kind: PosterKind, script: Script, theme: ThemeTokens): Map<String, String> {
        requireBeats(script)
        val kicker = kickerText(script, theme)
        val handle = handleText(script, theme)
        return when (kind) {
            PosterKind.STATEMENT,
            PosterKind.COVER_STATEMENT,
            -> {
                val statement = hookText(script).uppercase(Locale.ROOT)
                require(statement.isNotBlank()) { "script hook is blank" }
                mapOf(
                    "statement" to statement,
                    "sub" to secondBeatSentence(script),
                    "kicker" to kicker,
                    "handle" to handle,
                )
            }
            PosterKind.COVER_QUESTION -> {
                val question = hookText(script).uppercase(Locale.ROOT)
                require(question.isNotBlank()) { "script question is blank" }
                mapOf(
                    "question" to question,
                    "answer" to secondBeatSentence(script),
                    "kicker" to kicker,
                    "handle" to handle,
                )
            }
            PosterKind.STAT_HERO -> {
                val hook = hookText(script)
                val allText = script.beats.joinToString(" ") { "${it.onText} ${it.voice}" }
                val match = STAT_VALUE.find(hook) ?: STAT_VALUE.find(allText)
                require(match != null) { "script has no stat value" }
                val valueText = match.groupValues[1]
                val percent = valueText.replace(".", "").replace(",", ".")
                    .toDoubleOrNull()?.toInt()?.coerceIn(0, 100) ?: 0
                val label = hook.removeRange(match.range).trim().trim(',', ':', '-', '—')
                    .ifBlank { firstSentence(script.beats.first().voice) }
                val delta = STAT_DELTA.find(allText)?.value?.trim().orEmpty()
                val deltaUp = delta.startsWith("-") != true
                mapOf(
                    "value" to valueText,
                    "suffix" to match.groupValues[2],
                    "label" to label,
                    "percent" to percent.toString(),
                    "delta" to delta,
                    "deltaUp" to deltaUp.toString(),
                    "kicker" to kicker,
                    "handle" to handle,
                )
            }
            PosterKind.QUOTE_POSTER -> {
                val quote = firstSentence(script.beats.first().voice)
                require(quote.isNotBlank()) { "script quote is blank" }
                mapOf(
                    "quote" to quote,
                    "author" to accountLabel(script, theme).uppercase(Locale.ROOT),
                    "kicker" to kicker,
                    "handle" to handle,
                )
            }
            PosterKind.ENDCARD_FOLLOW -> {
                val tease = firstSentence(script.beats.last().voice).uppercase(Locale.ROOT)
                require(tease.isNotBlank()) { "script follow tease is blank" }
                mapOf(
                    "initial" to (accountLabel(script, theme).trim().firstOrNull()
                        ?.uppercaseChar()?.toString() ?: "M"),
                    "handle" to handle,
                    "tease" to tease,
                )
            }
            PosterKind.ENDCARD_LIST -> {
                val title = hookText(script).uppercase(Locale.ROOT)
                require(title.isNotBlank()) { "script hook is blank" }
                val items = script.beats.take(3)
                    .map { firstSentence(it.onText.ifBlank { it.voice }) }
                    .filter { it.isNotBlank() }
                require(items.isNotEmpty()) { "script has no list items" }
                mapOf(
                    "title" to title,
                    "items" to items.joinToString("|"),
                    "button" to "GUARDÁ ESTE VIDEO",
                    "handle" to handle,
                )
            }
        }
    }

    private fun requireBeats(script: Script) {
        require(script.beats.isNotEmpty()) { "script has no beats" }
    }

    private fun hookText(script: Script): String {
        val first = script.beats.first()
        return first.onText.ifBlank { first.voice }.trim()
    }

    private fun secondBeatSentence(script: Script): String =
        script.beats.getOrNull(1)?.voice?.let { firstSentence(it) }.orEmpty()

    private fun accountLabel(script: Script, theme: ThemeTokens): String =
        script.account.ifBlank { theme.meta.account }.trim()

    private fun kickerText(script: Script, theme: ThemeTokens): String =
        accountLabel(script, theme).replace('_', ' ').uppercase(Locale.ROOT)

    private fun handleText(script: Script, theme: ThemeTokens): String =
        "@" + accountLabel(script, theme).lowercase(Locale.ROOT).replace('_', '.')

    private fun firstSentence(text: String): String {
        val collapsed = text.trim().split(WHITESPACE).filter { it.isNotEmpty() }.joinToString(" ")
        val match = FIRST_SENTENCE.find(collapsed)
        return (match?.groupValues?.get(1) ?: collapsed).trim()
    }

    companion object {
        val POSTER_KINDS: List<PosterKind> = listOf(
            PosterKind.COVER_STATEMENT,
            PosterKind.COVER_QUESTION,
            PosterKind.STAT_HERO,
            PosterKind.QUOTE_POSTER,
            PosterKind.ENDCARD_FOLLOW,
            PosterKind.ENDCARD_LIST,
        )

        val COVER_KINDS: List<PosterKind> = listOf(
            PosterKind.STATEMENT,
            PosterKind.ENDCARD_FOLLOW,
        )

        val WHITESPACE = Regex("\\s+")
        val FIRST_SENTENCE = Regex("^(.+?[.!?])\\s")
        val STAT_VALUE = Regex("""(\d+(?:[.,]\d+)?)\s*(%?)""")
        val STAT_DELTA = Regex("""[+-]\d+(?:[.,]\d+)?\s*(%|pts|puntos)?""")
    }
}
