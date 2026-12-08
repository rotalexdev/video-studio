package com.rotalex.videostudio.core.engine.render.posters

import com.rotalex.videostudio.core.domain.PosterKind
import com.rotalex.videostudio.core.domain.PosterResult
import com.rotalex.videostudio.core.domain.Script
import com.rotalex.videostudio.core.domain.ThemeTokens
import java.awt.BasicStroke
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
 * Renders the six legacy posterkit templates (cover-statement,
 * cover-question, stat-hero, quote-poster, endcard-follow,
 * endcard-list) as deterministic PNGs with `java.awt`.
 *
 * Layouts and field derivation port `posterkit/engine/posterkit.js`:
 * token-pure colors (dark-scheme roles, per-role fallbacks), kicker
 * chip, `*word*` accent in display text, primary rule, footer
 * handle/tag, delta chip + ring for stat-hero, avatar/handle/tease/
 * button endcard and numbered check list endcard. Every poster is a
 * single absolute state — a pure function of script, theme, and size.
 * The legacy Anton display font and Chromium export are not used;
 * bold sans stands in (same divergence class as the covers builder).
 */
class PosterKitBuilder {

    fun renderCoverStatement(
        script: Script,
        theme: ThemeTokens,
        outPath: Path,
        width: Int = DEFAULT_WIDTH,
        height: Int = DEFAULT_HEIGHT,
    ): PosterResult {
        requireBeats(script)
        val statement = hookText(script).uppercase(Locale.ROOT)
        require(statement.isNotBlank()) { "script hook is blank" }
        val sub = script.beats.getOrNull(1)?.voice?.let { firstSentence(it) }.orEmpty()
        return render(PosterKind.COVER_STATEMENT, theme, outPath, width, height, deco = true) { g, p ->
            val marginX = marginX(width)
            var y = (height * 0.09).toInt()
            y = kickerChip(g, p, kickerText(script, theme), marginX, y, width)
            y += (height * 0.07).toInt()
            val (size, lines) = shrinkToFit(
                g, statement, (width * 0.13).toInt(), (width * 0.05).toInt(),
                width - 2 * marginX, (height * 0.42).toInt(),
            )
            y = drawAccentLines(g, p, lines, marginX, y, lineHeight(size), width)
            if (sub.isNotBlank()) {
                y += (height * 0.035).toInt()
                drawSubText(g, p, sub, marginX, y, width - 2 * marginX, width)
            }
            footer(g, p, handleText(script, theme), "", width, height)
        }
    }

    fun renderCoverQuestion(
        script: Script,
        theme: ThemeTokens,
        outPath: Path,
        width: Int = DEFAULT_WIDTH,
        height: Int = DEFAULT_HEIGHT,
    ): PosterResult {
        requireBeats(script)
        val question = hookText(script).uppercase(Locale.ROOT)
        require(question.isNotBlank()) { "script question is blank" }
        val answer = script.beats.getOrNull(1)?.voice?.let { firstSentence(it) }.orEmpty()
        return render(PosterKind.COVER_QUESTION, theme, outPath, width, height, deco = true) { g, p ->
            val marginX = marginX(width)
            var y = (height * 0.09).toInt()
            y = kickerChip(g, p, kickerText(script, theme), marginX, y, width)
            y += (height * 0.07).toInt()
            val (size, lines) = shrinkToFit(
                g, question, (width * 0.115).toInt(), (width * 0.05).toInt(),
                width - 2 * marginX, (height * 0.42).toInt(),
            )
            y = drawAccentLines(g, p, lines, marginX, y, lineHeight(size), width)
            y += (height * 0.03).toInt()
            rule(g, p, marginX, y, width)
            if (answer.isNotBlank()) {
                y += (height * 0.045).toInt()
                drawSubText(g, p, answer, marginX, y, width - 2 * marginX, width)
            }
            footer(g, p, handleText(script, theme), "", width, height)
        }
    }

    fun renderStatHero(
        script: Script,
        theme: ThemeTokens,
        outPath: Path,
        width: Int = DEFAULT_WIDTH,
        height: Int = DEFAULT_HEIGHT,
    ): PosterResult {
        requireBeats(script)
        val hook = hookText(script)
        val allText = script.beats.joinToString(" ") { "${it.onText} ${it.voice}" }
        val match = STAT_VALUE.find(hook) ?: STAT_VALUE.find(allText)
        require(match != null) { "script has no stat value" }
        val valueText = match.groupValues[1]
        val suffix = match.groupValues[2]
        val percent = valueText.replace(".", "").replace(",", ".")
            .toDoubleOrNull()?.toInt()?.coerceIn(0, 100) ?: 0
        val label = hook.removeRange(match.range).trim().trim(',', ':', '-', '—')
            .ifBlank { firstSentence(script.beats.first().voice) }
        val deltaMatch = STAT_DELTA.find(allText)
        val deltaText = deltaMatch?.value?.trim().orEmpty()
        val deltaUp = deltaMatch?.value?.startsWith("-") != true
        return render(PosterKind.STAT_HERO, theme, outPath, width, height, deco = true) { g, p ->
            val marginX = marginX(width)
            var y = (height * 0.09).toInt()
            y = kickerChip(g, p, kickerText(script, theme), marginX, y, width)
            y += (height * 0.09).toInt()
            val valueSize = (width * 0.24).toInt()
            val valueFont = Font(Font.SANS_SERIF, Font.BOLD, valueSize)
            g.font = valueFont
            g.color = p.primary
            val valueMetrics = g.fontMetrics
            val valueBaseline = y + valueMetrics.ascent
            g.drawString(valueText, marginX, valueBaseline)
            var cursorX = marginX + valueMetrics.stringWidth(valueText)
            if (suffix.isNotBlank()) {
                val suffixFont = Font(Font.SANS_SERIF, Font.BOLD, (width * 0.12).toInt())
                g.font = suffixFont
                val suffixMetrics = g.fontMetrics
                cursorX += (width * 0.016).toInt()
                g.drawString(suffix, cursorX, valueBaseline)
                cursorX += suffixMetrics.stringWidth(suffix)
            }
            y = valueBaseline + valueMetrics.descent + (height * 0.03).toInt()
            if (deltaText.isNotBlank()) {
                deltaChip(g, p, (if (deltaUp) "▲ " else "▼ ") + deltaText, marginX, y, width)
                y += (height * 0.09).toInt()
            }
            val ringDiameter = (width * 0.34).toInt()
            ring(g, p, marginX, y, ringDiameter, percent, width)
            drawSubText(
                g, p, label,
                x = marginX + ringDiameter + (width * 0.04).toInt(),
                y = y + (ringDiameter / 3),
                maxWidth = width - 2 * marginX - ringDiameter - (width * 0.04).toInt(),
                width = width,
            )
            footer(g, p, handleText(script, theme), "", width, height)
        }
    }

    fun renderQuotePoster(
        script: Script,
        theme: ThemeTokens,
        outPath: Path,
        width: Int = DEFAULT_WIDTH,
        height: Int = QUOTE_HEIGHT,
    ): PosterResult {
        requireBeats(script)
        val quote = firstSentence(script.beats.first().voice)
        require(quote.isNotBlank()) { "script quote is blank" }
        return render(PosterKind.QUOTE_POSTER, theme, outPath, width, height, deco = true) { g, p ->
            val marginX = marginX(width)
            var y = (height * 0.09).toInt()
            y = kickerChip(g, p, kickerText(script, theme), marginX, y, width)
            y += (height * 0.08).toInt()
            val markFont = Font(Font.SANS_SERIF, Font.PLAIN, (width * 0.14).toInt())
            g.font = markFont
            g.color = p.primary
            val markMetrics = g.fontMetrics
            g.drawString("“", marginX, y + markMetrics.ascent)
            y += markMetrics.height + (height * 0.02).toInt()
            val (size, lines) = shrinkToFit(
                g, quote, (width * 0.064).toInt(), (width * 0.04).toInt(),
                width - 2 * marginX, (height * 0.4).toInt(),
            )
            g.font = Font(Font.SANS_SERIF, Font.BOLD, size)
            g.color = p.onSurface
            val metrics = g.fontMetrics
            var baseline = y + metrics.ascent
            for (line in lines) {
                g.drawString(line, marginX, baseline)
                baseline += lineHeight(size)
            }
            y = baseline + (height * 0.03).toInt()
            rule(g, p, marginX, y, width)
            y += (height * 0.06).toInt()
            g.font = Font(Font.SANS_SERIF, Font.BOLD, (width * 0.032).toInt())
            g.color = p.onSurfaceVariant
            g.drawString(
                accountLabel(script, theme).uppercase(Locale.ROOT),
                marginX,
                y + g.fontMetrics.ascent,
            )
            footer(g, p, handleText(script, theme), "", width, height)
        }
    }

    fun renderEndcardFollow(
        script: Script,
        theme: ThemeTokens,
        outPath: Path,
        width: Int = DEFAULT_WIDTH,
        height: Int = DEFAULT_HEIGHT,
    ): PosterResult {
        requireBeats(script)
        val tease = firstSentence(script.beats.last().voice).uppercase(Locale.ROOT)
        require(tease.isNotBlank()) { "script follow tease is blank" }
        val handle = handleText(script, theme)
        val initial = accountLabel(script, theme).trim().firstOrNull()
            ?.uppercaseChar()?.toString() ?: "M"
        return render(PosterKind.ENDCARD_FOLLOW, theme, outPath, width, height, deco = false) { g, p ->
            val centerX = width / 2
            val avatarDiameter = (width * 0.22).toInt()
            val avatarX = centerX - avatarDiameter / 2
            val avatarY = (height * 0.30).toInt()
            g.color = p.primaryContainer
            g.fillOval(avatarX, avatarY, avatarDiameter, avatarDiameter)
            g.color = p.surface
            g.stroke = BasicStroke((width * 0.006).toFloat())
            val inset = (width * 0.006).toInt()
            g.drawOval(avatarX + inset, avatarY + inset, avatarDiameter - 2 * inset, avatarDiameter - 2 * inset)
            g.stroke = BasicStroke(1f)
            val initialFont = Font(Font.SANS_SERIF, Font.BOLD, (width * 0.09).toInt())
            g.font = initialFont
            g.color = p.onPrimaryContainer
            val initialMetrics = g.fontMetrics
            g.drawString(
                initial,
                centerX - initialMetrics.stringWidth(initial) / 2,
                avatarY + avatarDiameter / 2 + initialMetrics.ascent / 2,
            )
            var y = avatarY + avatarDiameter + (height * 0.055).toInt()
            val handleFont = Font(Font.SANS_SERIF, Font.BOLD, (width * 0.046).toInt())
            g.font = handleFont
            g.color = p.onSurface
            val handleMetrics = g.fontMetrics
            g.drawString(handle, centerX - handleMetrics.stringWidth(handle) / 2, y + handleMetrics.ascent)
            y += handleMetrics.height + (height * 0.025).toInt()
            val teaseFont = Font(Font.SANS_SERIF, Font.BOLD, (width * 0.032).toInt())
            val teaseLines = wrap(g, tease, teaseFont, width - 2 * marginX(width))
            g.font = teaseFont
            g.color = p.onSurfaceVariant
            val teaseMetrics = g.fontMetrics
            var baseline = y + teaseMetrics.ascent
            for (line in teaseLines) {
                g.drawString(line, centerX - teaseMetrics.stringWidth(line) / 2, baseline)
                baseline += (teaseMetrics.height * 1.3).toInt()
            }
            y = baseline + (height * 0.04).toInt()
            pillButtonCentered(g, p, "SEGUIR", centerX, y, width)
            footer(g, p, handle, "", width, height)
        }
    }

    fun renderEndcardList(
        script: Script,
        theme: ThemeTokens,
        outPath: Path,
        width: Int = DEFAULT_WIDTH,
        height: Int = DEFAULT_HEIGHT,
    ): PosterResult {
        requireBeats(script)
        val title = hookText(script).uppercase(Locale.ROOT)
        require(title.isNotBlank()) { "script hook is blank" }
        val items = script.beats.take(3)
            .map { firstSentence(it.onText.ifBlank { it.voice }) }
            .filter { it.isNotBlank() }
        require(items.isNotEmpty()) { "script has no list items" }
        return render(PosterKind.ENDCARD_LIST, theme, outPath, width, height, deco = false) { g, p ->
            val marginX = marginX(width)
            val contentW = width - 2 * marginX
            var y = (height * 0.10).toInt()
            val (size, lines) = shrinkToFit(
                g, title, (width * 0.085).toInt(), (width * 0.045).toInt(),
                contentW, (height * 0.22).toInt(),
            )
            g.font = Font(Font.SANS_SERIF, Font.BOLD, size)
            g.color = p.onSurface
            val metrics = g.fontMetrics
            var baseline = y + metrics.ascent
            for (line in lines) {
                g.drawString(line, marginX, baseline)
                baseline += lineHeight(size)
            }
            y = baseline + (height * 0.035).toInt()
            val rowHeight = (height * 0.075).toInt()
            val rowGap = (height * 0.02).toInt()
            val itemFont = Font(Font.SANS_SERIF, Font.PLAIN, (width * 0.04).toInt())
            items.forEachIndexed { index, item ->
                g.color = p.surfaceContainer
                g.fillRoundRect(marginX, y, contentW, rowHeight, (width * 0.014).toInt(), (width * 0.014).toInt())
                val checkSize = (width * 0.05).toInt()
                checkMark(
                    g, p,
                    marginX + (width * 0.03).toInt(),
                    y + rowHeight / 2 - checkSize / 2,
                    checkSize,
                )
                g.font = itemFont
                g.color = p.onSurface
                val itemMetrics = g.fontMetrics
                val textLines = wrap(
                    g, "${index + 1}. $item", itemFont,
                    contentW - (width * 0.03).toInt() * 2 - checkSize - (width * 0.026).toInt(),
                )
                var textBaseline = y + rowHeight / 2 - (textLines.size * lineHeight(itemFont.size)) / 2 +
                    itemMetrics.ascent
                for (line in textLines) {
                    g.drawString(
                        line,
                        marginX + (width * 0.03).toInt() + checkSize + (width * 0.026).toInt(),
                        textBaseline,
                    )
                    textBaseline += lineHeight(itemFont.size)
                }
                y += rowHeight + rowGap
            }
            y += (height * 0.015).toInt()
            pillButton(g, p, "GUARDÁ ESTE VIDEO", marginX, y, width)
            footer(g, p, handleText(script, theme), "RECAP", width, height)
        }
    }

    fun buildAll(
        script: Script,
        theme: ThemeTokens,
        outDir: Path,
    ): List<PosterResult> {
        requireBeats(script)
        return listOf(
            renderCoverStatement(script, theme, outDir.resolve(PosterKind.COVER_STATEMENT.fileName)),
            renderCoverQuestion(script, theme, outDir.resolve(PosterKind.COVER_QUESTION.fileName)),
            renderStatHero(script, theme, outDir.resolve(PosterKind.STAT_HERO.fileName)),
            renderQuotePoster(script, theme, outDir.resolve(PosterKind.QUOTE_POSTER.fileName)),
            renderEndcardFollow(script, theme, outDir.resolve(PosterKind.ENDCARD_FOLLOW.fileName)),
            renderEndcardList(script, theme, outDir.resolve(PosterKind.ENDCARD_LIST.fileName)),
        )
    }

    private fun render(
        kind: PosterKind,
        theme: ThemeTokens,
        outPath: Path,
        width: Int,
        height: Int,
        deco: Boolean,
        block: (Graphics2D, PosterPalette) -> Unit,
    ): PosterResult {
        require(width > 0 && height > 0) { "poster width and height must be positive" }
        val palette = palette(theme)
        val image = BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB)
        val graphics = image.createGraphics()
        try {
            graphics.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
            graphics.setRenderingHint(
                RenderingHints.KEY_TEXT_ANTIALIASING,
                RenderingHints.VALUE_TEXT_ANTIALIAS_ON,
            )
            graphics.color = palette.surface
            graphics.fillRect(0, 0, width, height)
            if (deco) {
                graphics.color = withAlpha(palette.primaryContainer, 150)
                graphics.fillOval(
                    (-width * 0.28).toInt(), (-height * 0.14).toInt(),
                    (width * 0.9).toInt(), (height * 0.46).toInt(),
                )
                graphics.color = withAlpha(palette.tertiaryContainer, 120)
                graphics.fillOval(
                    (width * 0.46).toInt(), (height * 0.72).toInt(),
                    (width * 0.74).toInt(), (height * 0.38).toInt(),
                )
            }
            block(graphics, palette)
        } finally {
            graphics.dispose()
        }
        outPath.parent?.let { Files.createDirectories(it) }
        check(ImageIO.write(image, "png", outPath.toFile())) { "Failed to write PNG: $outPath" }
        return PosterResult(kind = kind, path = outPath.toString(), width = width, height = height)
    }

    private fun kickerChip(g: Graphics2D, p: PosterPalette, text: String, x: Int, y: Int, width: Int): Int {
        val font = Font(Font.SANS_SERIF, Font.BOLD, (width * 0.026).toInt().coerceAtLeast(12))
        g.font = font
        val metrics = g.fontMetrics
        val padX = (width * 0.032).toInt()
        val padY = (width * 0.014).toInt()
        val chipW = metrics.stringWidth(text) + 2 * padX
        val chipH = metrics.height + 2 * padY
        g.color = p.secondaryContainer
        g.fillRoundRect(x, y, chipW, chipH, (width * 0.008).toInt(), (width * 0.008).toInt())
        g.color = p.onSecondaryContainer
        g.drawString(text, x + padX, y + padY + metrics.ascent)
        return y + chipH
    }

    private fun footer(g: Graphics2D, p: PosterPalette, cta: String, tag: String, width: Int, height: Int) {
        if (cta.isBlank() && tag.isBlank()) return
        val font = Font(Font.SANS_SERIF, Font.BOLD, (width * 0.028).toInt().coerceAtLeast(12))
        g.font = font
        val metrics = g.fontMetrics
        var x = marginX(width)
        val baseline = height - (width * 0.07).toInt()
        g.color = p.onSurfaceVariant
        if (cta.isNotBlank()) {
            g.drawString(cta, x, baseline)
            x += metrics.stringWidth(cta)
        }
        if (tag.isNotBlank()) {
            val dot = (width * 0.012).toInt().coerceAtLeast(4)
            x += (width * 0.024).toInt()
            g.color = p.primary
            g.fillOval(x, baseline - dot, dot, dot)
            x += dot + (width * 0.024).toInt()
            g.color = p.onSurfaceVariant
            g.drawString(tag, x, baseline)
        }
    }

    private fun rule(g: Graphics2D, p: PosterPalette, x: Int, y: Int, width: Int) {
        g.color = p.primary
        val ruleH = (width * 0.007).toInt().coerceAtLeast(4)
        g.fillRoundRect(x, y, (width * 0.12).toInt(), ruleH, ruleH, ruleH)
    }

    private fun drawSubText(
        g: Graphics2D,
        p: PosterPalette,
        text: String,
        x: Int,
        y: Int,
        maxWidth: Int,
        width: Int,
    ): Int {
        val font = Font(Font.SANS_SERIF, Font.PLAIN, (width * 0.04).toInt().coerceAtLeast(12))
        val lines = wrap(g, text, font, maxWidth)
        g.font = font
        g.color = p.onSurfaceVariant
        val metrics = g.fontMetrics
        var baseline = y + metrics.ascent
        for (line in lines) {
            g.drawString(line, x, baseline)
            baseline += (metrics.height * 1.4).toInt()
        }
        return baseline
    }

    private fun drawAccentLines(
        g: Graphics2D,
        p: PosterPalette,
        lines: List<String>,
        x: Int,
        startBaseline: Int,
        lineH: Int,
        width: Int,
    ): Int {
        val metrics = g.fontMetrics
        var baseline = startBaseline + metrics.ascent
        for (line in lines) {
            var cursorX = x
            val words = line.split(WHITESPACE).filter { it.isNotEmpty() }
            words.forEachIndexed { index, word ->
                val accent = word.length > 2 && word.startsWith("*") && word.endsWith("*")
                val clean = word.trim('*')
                val paint = if (accent) p.primary else p.onSurface
                g.color = paint
                g.drawString(clean, cursorX, baseline)
                cursorX += metrics.stringWidth(clean)
                if (index != words.lastIndex) {
                    cursorX += metrics.stringWidth(" ")
                }
            }
            baseline += lineH
        }
        return baseline
    }

    private fun deltaChip(g: Graphics2D, p: PosterPalette, text: String, x: Int, y: Int, width: Int): Int {
        val font = Font(Font.SANS_SERIF, Font.BOLD, (width * 0.028).toInt().coerceAtLeast(12))
        g.font = font
        val metrics = g.fontMetrics
        val padX = (width * 0.026).toInt()
        val padY = (width * 0.012).toInt()
        val chipW = metrics.stringWidth(text) + 2 * padX
        val chipH = metrics.height + 2 * padY
        g.color = p.tertiaryContainer
        g.fillRoundRect(x, y, chipW, chipH, chipH / 2, chipH / 2)
        g.color = p.onTertiaryContainer
        g.drawString(text, x + padX, y + padY + metrics.ascent)
        return y + chipH
    }

    private fun ring(g: Graphics2D, p: PosterPalette, x: Int, y: Int, diameter: Int, percent: Int, width: Int) {
        val strokeWidth = (width * 0.035).toFloat()
        g.color = withAlpha(p.onSurfaceVariant, 90)
        g.stroke = BasicStroke(strokeWidth)
        g.drawOval(x, y, diameter, diameter)
        g.color = p.primary
        g.drawArc(x, y, diameter, diameter, 90, -((percent.coerceIn(0, 100) * 360) / 100))
        g.stroke = BasicStroke(1f)
    }

    private fun pillButton(
        g: Graphics2D,
        p: PosterPalette,
        text: String,
        leftX: Int,
        topY: Int,
        width: Int,
    ): Int {
        val font = Font(Font.SANS_SERIF, Font.BOLD, (width * 0.036).toInt().coerceAtLeast(12))
        g.font = font
        val metrics = g.fontMetrics
        val padX = (width * 0.055).toInt()
        val padY = (width * 0.028).toInt()
        val boltW = (width * 0.04).toInt()
        val gap = (width * 0.016).toInt()
        val totalW = padX + boltW + gap + metrics.stringWidth(text) + padX
        val totalH = metrics.height + 2 * padY
        g.color = p.primary
        g.fillRoundRect(leftX, topY, totalW, totalH, totalH / 2, totalH / 2)
        val boltH = (totalH * 0.45).toInt()
        val boltX = leftX + padX
        val boltY = topY + (totalH - boltH) / 2
        val bolt = java.awt.Polygon(
            intArrayOf(
                boltX + (boltW * 0.55).toInt(),
                boltX + (boltW * 0.15).toInt(),
                boltX + (boltW * 0.42).toInt(),
                boltX + (boltW * 0.30).toInt(),
                boltX + (boltW * 0.85).toInt(),
                boltX + (boltW * 0.58).toInt(),
            ),
            intArrayOf(
                boltY,
                boltY + (boltH * 0.55).toInt(),
                boltY + (boltH * 0.55).toInt(),
                boltY + boltH,
                boltY + (boltH * 0.45).toInt(),
                boltY + (boltH * 0.45).toInt(),
            ),
            6,
        )
        g.color = p.onPrimary
        g.fillPolygon(bolt)
        g.drawString(text, boltX + boltW + gap, topY + padY + metrics.ascent)
        return topY + totalH
    }

    private fun pillButtonCentered(
        g: Graphics2D,
        p: PosterPalette,
        text: String,
        centerX: Int,
        topY: Int,
        width: Int,
    ): Int {
        val font = Font(Font.SANS_SERIF, Font.BOLD, (width * 0.036).toInt().coerceAtLeast(12))
        val metrics = g.getFontMetrics(font)
        val totalW = (width * 0.055).toInt() * 2 + (width * 0.04).toInt() +
            (width * 0.016).toInt() + metrics.stringWidth(text)
        return pillButton(g, p, text, centerX - totalW / 2, topY, width)
    }

    private fun checkMark(g: Graphics2D, p: PosterPalette, x: Int, y: Int, size: Int) {
        g.color = p.primary
        g.stroke = BasicStroke((size * 0.18).toFloat(), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)
        val xs = intArrayOf(x, x + (size * 0.35).toInt(), x + size)
        val ys = intArrayOf(y + (size * 0.55).toInt(), y + (size * 0.8).toInt(), y + (size * 0.2).toInt())
        g.drawPolyline(xs, ys, 3)
        g.stroke = BasicStroke(1f)
    }

    private fun shrinkToFit(
        g: Graphics2D,
        text: String,
        startSize: Int,
        minSize: Int,
        maxWidth: Int,
        maxBlockHeight: Int,
    ): Pair<Int, List<String>> {
        var size = startSize.coerceAtLeast(12)
        val floor = minSize.coerceAtLeast(12)
        var lines = wrap(g, text, Font(Font.SANS_SERIF, Font.BOLD, size), maxWidth)
        while (lines.size * lineHeight(size) > maxBlockHeight && size > floor) {
            size = (size * 0.9).toInt().coerceAtLeast(floor)
            lines = wrap(g, text, Font(Font.SANS_SERIF, Font.BOLD, size), maxWidth)
        }
        return size to lines
    }

    private fun wrap(g: Graphics2D, text: String, font: Font, maxWidth: Int): List<String> {
        val metrics = g.getFontMetrics(font)
        val words = text.trim().split(WHITESPACE).filter { it.isNotEmpty() }
        if (words.isEmpty()) return emptyList()
        val lines = mutableListOf<String>()
        var current = ""
        for (rawWord in words) {
            var word = rawWord
            while (metrics.stringWidth(word) > maxWidth && word.length > 1) {
                var take = word.length
                while (take > 1 && metrics.stringWidth(word.substring(0, take)) > maxWidth) {
                    take--
                }
                val part = word.substring(0, take)
                if (current.isNotEmpty()) {
                    lines += current
                    current = ""
                }
                lines += part
                word = word.substring(take)
            }
            if (word.isEmpty()) continue
            val candidate = if (current.isEmpty()) word else "$current $word"
            if (metrics.stringWidth(candidate) <= maxWidth) {
                current = candidate
            } else {
                if (current.isNotEmpty()) lines += current
                current = word
            }
        }
        if (current.isNotEmpty()) lines += current
        return lines
    }

    private fun lineHeight(fontSize: Int): Int = (fontSize * 1.15).toInt()

    private fun marginX(width: Int): Int = (width * 0.08).toInt()

    private fun requireBeats(script: Script) {
        require(script.beats.isNotEmpty()) { "script has no beats" }
    }

    private fun hookText(script: Script): String =
        script.beats.first().onText.ifBlank { script.beats.first().voice }.trim()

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

    private fun palette(theme: ThemeTokens): PosterPalette = PosterPalette(
        surface = role(theme, "surface", "#271816"),
        onSurface = role(theme, "on-surface", "#FFEDEA"),
        onSurfaceVariant = role(theme, "on-surface-variant", "#CDB8B3"),
        primary = role(theme, "primary", "#FFB4AC"),
        onPrimary = role(theme, "on-primary", "#690007"),
        primaryContainer = role(theme, "primary-container", "#66231E"),
        onPrimaryContainer = role(theme, "on-primary-container", "#FFDAD5"),
        secondaryContainer = role(theme, "secondary-container", "#53433F"),
        onSecondaryContainer = role(theme, "on-secondary-container", "#E9D9D3"),
        tertiaryContainer = role(theme, "tertiary-container", "#5C4033"),
        onTertiaryContainer = role(theme, "on-tertiary-container", "#FFDCC2"),
        surfaceContainer = role(theme, "surface-container", "#3A2420"),
    )

    private fun role(theme: ThemeTokens, name: String, fallbackHex: String): Color =
        parseHex(theme.color(name, dark = true)) ?: parseHex(fallbackHex)!!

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

    private fun withAlpha(color: Color, alpha: Int): Color =
        Color(color.red, color.green, color.blue, alpha.coerceIn(0, 255))

    private data class PosterPalette(
        val surface: Color,
        val onSurface: Color,
        val onSurfaceVariant: Color,
        val primary: Color,
        val onPrimary: Color,
        val primaryContainer: Color,
        val onPrimaryContainer: Color,
        val secondaryContainer: Color,
        val onSecondaryContainer: Color,
        val tertiaryContainer: Color,
        val onTertiaryContainer: Color,
        val surfaceContainer: Color,
    )

    companion object {
        const val DEFAULT_WIDTH = 1080
        const val DEFAULT_HEIGHT = 1920
        const val QUOTE_HEIGHT = 1080
        val WHITESPACE = Regex("\\s+")
        val FIRST_SENTENCE = Regex("^(.+?[.!?])\\s")
        val STAT_VALUE = Regex("""(\d+(?:[.,]\d+)?)\s*(%?)""")
        val STAT_DELTA = Regex("""[+-]\d+(?:[.,]\d+)?\s*(%|pts|puntos)?""")
    }
}
