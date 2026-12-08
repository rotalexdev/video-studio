package com.rotalex.videostudio.core.engine.render.posters

import com.rotalex.videostudio.core.domain.PosterKind
import com.rotalex.videostudio.core.domain.PosterResult
import com.rotalex.videostudio.core.domain.Script
import com.rotalex.videostudio.core.domain.ThemeTokens
import java.awt.Color
import java.awt.Font
import java.awt.Graphics2D
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.nio.file.Files
import java.nio.file.Path
import java.util.Locale
import javax.imageio.ImageIO

/**
 * Renders the deterministic cover and endcard posters of a script as
 * PNG files with `java.awt` (no external dependencies).
 *
 * Both posters share the same theme treatment: the dark surface as the
 * background (falling back to `#111111`), the on-surface color for the
 * main text, the primary color for the account kicker and the accent
 * bar at the bottom. The account label is used as a small kicker at the
 * top when the script or theme provides one. The main text is
 * uppercased, wrapped word by word to the poster width, drawn centered
 * in bold sans, and shrunk deterministically until the wrapped block
 * fits the poster, so the layout is a pure function of the inputs.
 */
class PostersBuilder {
    fun renderStatementCover(
        script: Script,
        theme: ThemeTokens,
        outPath: Path,
        width: Int = DEFAULT_WIDTH,
        height: Int = DEFAULT_HEIGHT,
    ): PosterResult {
        require(script.beats.isNotEmpty()) { "script has no beats" }
        val hook = script.beats.first()
        val text = hook.onText.ifBlank { hook.voice }.trim().uppercase(Locale.ROOT)
        require(text.isNotBlank()) { "script hook is blank" }
        return renderPoster(PosterKind.STATEMENT, text, script, theme, outPath, width, height)
    }

    fun renderEndcardFollow(
        script: Script,
        theme: ThemeTokens,
        outPath: Path,
        width: Int = DEFAULT_WIDTH,
        height: Int = DEFAULT_HEIGHT,
    ): PosterResult {
        require(script.beats.isNotEmpty()) { "script has no beats" }
        val cta = firstSentence(script.beats.last().voice).uppercase(Locale.ROOT)
        require(cta.isNotBlank()) { "script follow CTA is blank" }
        return renderPoster(PosterKind.ENDCARD_FOLLOW, cta, script, theme, outPath, width, height)
    }

    fun buildAll(
        script: Script,
        theme: ThemeTokens,
        outDir: Path,
        width: Int = DEFAULT_WIDTH,
        height: Int = DEFAULT_HEIGHT,
    ): List<PosterResult> = listOf(
        renderStatementCover(script, theme, outDir.resolve(PosterKind.STATEMENT.fileName), width, height),
        renderEndcardFollow(script, theme, outDir.resolve(PosterKind.ENDCARD_FOLLOW.fileName), width, height),
    )

    private fun renderPoster(
        kind: PosterKind,
        text: String,
        script: Script,
        theme: ThemeTokens,
        outPath: Path,
        width: Int,
        height: Int,
    ): PosterResult {
        require(width > 0 && height > 0) { "poster width and height must be positive" }
        val background = parseHex(theme.color("surface", dark = true)) ?: parseHex(FALLBACK_BACKGROUND)!!
        val foreground = parseHex(theme.color("on-surface", dark = true)) ?: Color.WHITE
        val accent = parseHex(theme.color("primary", dark = true)) ?: foreground
        val accountLabel = script.account.ifBlank { theme.meta.account }.trim().uppercase(Locale.ROOT)

        val image = BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB)
        val graphics = image.createGraphics()
        try {
            graphics.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
            graphics.setRenderingHint(
                RenderingHints.KEY_TEXT_ANTIALIASING,
                RenderingHints.VALUE_TEXT_ANTIALIAS_ON,
            )
            graphics.color = background
            graphics.fillRect(0, 0, width, height)

            val marginX = width / 12
            val maxTextWidth = width - 2 * marginX
            if (accountLabel.isNotBlank()) {
                val kickerSize = (width / 36).coerceAtLeast(MIN_FONT_SIZE)
                val kickerFont = Font(Font.SANS_SERIF, Font.BOLD, kickerSize)
                graphics.font = kickerFont
                graphics.color = accent
                val metrics = graphics.fontMetrics
                val kickerX = (width - metrics.stringWidth(accountLabel)) / 2
                graphics.drawString(accountLabel, kickerX, height / 12 + metrics.ascent)
            }

            var fontSize = (width / 12).coerceAtLeast(MIN_FONT_SIZE)
            val minFontSize = (width / 54).coerceAtLeast(MIN_FONT_SIZE)
            var lines = wrap(text, graphics, fontSize, maxTextWidth)
            while (lines.size * lineHeight(fontSize) > height * MAX_BLOCK_FRACTION && fontSize > minFontSize) {
                fontSize = (fontSize * SHRINK_FACTOR).toInt().coerceAtLeast(minFontSize)
                lines = wrap(text, graphics, fontSize, maxTextWidth)
            }
            val mainFont = Font(Font.SANS_SERIF, Font.BOLD, fontSize)
            graphics.font = mainFont
            graphics.color = foreground
            val metrics = graphics.fontMetrics
            val blockHeight = lines.size * lineHeight(fontSize)
            var baseline = (height - blockHeight) / 2 + metrics.ascent
            for (line in lines) {
                val x = (width - metrics.stringWidth(line)) / 2
                graphics.drawString(line, x, baseline)
                baseline += lineHeight(fontSize)
            }

            val barHeight = (height / 48).coerceAtLeast(MIN_BAR_HEIGHT)
            val barY = height - barHeight - height / 24
            graphics.color = accent
            graphics.fillRect(marginX, barY, width - 2 * marginX, barHeight)
        } finally {
            graphics.dispose()
        }

        outPath.parent?.let { Files.createDirectories(it) }
        check(ImageIO.write(image, "png", outPath.toFile())) { "Failed to write PNG: $outPath" }
        return PosterResult(kind = kind, path = outPath.toString(), width = width, height = height)
    }

    private fun wrap(text: String, graphics: Graphics2D, fontSize: Int, maxWidth: Int): List<String> {
        val metrics = graphics.getFontMetrics(Font(Font.SANS_SERIF, Font.BOLD, fontSize))
        val words = text.trim().split(WHITESPACE).filter { it.isNotEmpty() }
        if (words.isEmpty()) return emptyList()
        val lines = mutableListOf<String>()
        var current = words.first()
        for (word in words.drop(1)) {
            val candidate = "$current $word"
            if (metrics.stringWidth(candidate) <= maxWidth) {
                current = candidate
            } else {
                lines += current
                current = word
            }
        }
        lines += current
        return lines
    }

    private fun lineHeight(fontSize: Int): Int = (fontSize * LINE_HEIGHT_FACTOR).toInt()

    private fun firstSentence(text: String): String {
        val collapsed = text.trim().split(WHITESPACE).filter { it.isNotEmpty() }.joinToString(" ")
        val match = FIRST_SENTENCE.find(collapsed)
        return (match?.groupValues?.get(1) ?: collapsed).trim()
    }

    private fun parseHex(hex: String?): Color? {
        if (hex.isNullOrBlank()) return null
        val digits = hex.removePrefix("#")
        if (digits.length != 6) return null
        return try {
            Color(
                digits.substring(0, 2).toInt(16),
                digits.substring(2, 4).toInt(16),
                digits.substring(4, 6).toInt(16),
            )
        } catch (error: NumberFormatException) {
            null
        }
    }

    companion object {
        const val DEFAULT_WIDTH = 1080
        const val DEFAULT_HEIGHT = 1920
        const val FALLBACK_BACKGROUND = "#111111"
        const val MIN_FONT_SIZE = 12
        const val MIN_BAR_HEIGHT = 8
        const val MAX_BLOCK_FRACTION = 0.65
        const val SHRINK_FACTOR = 0.9
        const val LINE_HEIGHT_FACTOR = 1.2
        val WHITESPACE = Regex("\\s+")
        val FIRST_SENTENCE = Regex("^(.+?[.!?])\\s")
    }
}
