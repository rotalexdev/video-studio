package com.rotalex.videostudio.cli

import com.github.ajalt.clikt.core.CliktCommand
import com.github.ajalt.clikt.core.ProgramResult
import com.github.ajalt.clikt.parameters.arguments.argument
import com.github.ajalt.clikt.parameters.options.option
import com.github.ajalt.clikt.parameters.options.required
import com.github.ajalt.clikt.parameters.types.path
import com.rotalex.videostudio.core.engine.render.ThemeTokensLoader
import com.rotalex.videostudio.core.engine.render.posters.PosterKitBuilder
import com.rotalex.videostudio.core.engine.render.posters.PostersBuilder
import com.rotalex.videostudio.core.engine.script.LegacyScriptReader

class CoversCommand : CliktCommand(name = "covers") {
    override fun run() = Unit
}

class CoversBuildCommand : CliktCommand(name = "build") {
    private val script by argument("script").path()
    private val themeAccount by option("--theme-account").required()
    private val outDir by option("--out-dir").path().required()

    override fun run() {
        val parsed = try {
            LegacyScriptReader().read(script)
        } catch (error: IllegalArgumentException) {
            echo(error.message)
            throw ProgramResult(5)
        }
        val theme = try {
            ThemeTokensLoader().loadBundled(themeAccount)
        } catch (error: IllegalArgumentException) {
            echo(error.message)
            throw ProgramResult(5)
        }
        val results = try {
            PostersBuilder().buildAll(parsed, theme, outDir)
        } catch (error: IllegalArgumentException) {
            echo(error.message)
            throw ProgramResult(5)
        }
        echo(
            "covers: ${results.joinToString(" · ") { "${it.kind.fileName} (${it.width}x${it.height})" }} " +
                "-> $outDir",
        )
    }
}

class PostersCommand : CliktCommand(name = "posters") {
    override fun run() = Unit
}

class PostersBuildCommand : CliktCommand(name = "build") {
    private val script by argument("script").path()
    private val themeAccount by option("--theme-account").required()
    private val outDir by option("--out-dir").path().required()

    override fun run() {
        val parsed = try {
            LegacyScriptReader().read(script)
        } catch (error: IllegalArgumentException) {
            echo(error.message)
            throw ProgramResult(5)
        }
        val theme = try {
            ThemeTokensLoader().loadBundled(themeAccount)
        } catch (error: IllegalArgumentException) {
            echo(error.message)
            throw ProgramResult(5)
        }
        val results = try {
            PosterKitBuilder().buildAll(parsed, theme, outDir)
        } catch (error: IllegalArgumentException) {
            echo(error.message)
            throw ProgramResult(5)
        }
        echo(
            "posters: ${results.joinToString(" · ") { "${it.kind.fileName} (${it.width}x${it.height})" }} " +
                "-> $outDir",
        )
    }
}
