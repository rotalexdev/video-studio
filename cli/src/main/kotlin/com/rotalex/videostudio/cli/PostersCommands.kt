package com.rotalex.videostudio.cli

import com.github.ajalt.clikt.core.CliktCommand
import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.core.ProgramResult
import com.github.ajalt.clikt.parameters.arguments.argument
import com.github.ajalt.clikt.parameters.options.help
import com.github.ajalt.clikt.parameters.options.option
import com.github.ajalt.clikt.parameters.options.required
import com.github.ajalt.clikt.parameters.types.path
import com.rotalex.videostudio.core.data.Workspace
import com.rotalex.videostudio.core.engine.render.ComposePostersService
import com.rotalex.videostudio.core.engine.render.FastComposeRunner
import com.rotalex.videostudio.core.engine.render.ThemeTokensLoader
import com.rotalex.videostudio.core.engine.script.LegacyScriptReader

class CoversCommand : CliktCommand(name = "covers") {
    override fun help(context: Context): String = "Build covers (covers build)."

    override fun run() = Unit
}

class CoversBuildCommand : CliktCommand(name = "build") {
    override fun help(context: Context): String = "Build 1080x1920 covers (T31)."

    private val script by argument("script").path()
    private val themeAccount by option("--theme-account").required().help("Bundled theme account id.")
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
        val service = ComposePostersService(FastComposeRunner(Workspace.detect().root))
        val results = try {
            service.buildCovers(parsed, theme, outDir)
        } catch (error: IllegalArgumentException) {
            echo(error.message)
            throw ProgramResult(5)
        } catch (error: IllegalStateException) {
            echo(error.message)
            throw ProgramResult(4)
        }
        echo(
            "covers: ${results.joinToString(" · ") { "${it.kind.fileName} (${it.width}x${it.height})" }} " +
                "-> $outDir",
        )
    }
}

class PostersCommand : CliktCommand(name = "posters") {
    override fun help(context: Context): String = "Build posters (posters build)."

    override fun run() = Unit
}

class PostersBuildCommand : CliktCommand(name = "build") {
    override fun help(context: Context): String = "Build posters."

    private val script by argument("script").path()
    private val themeAccount by option("--theme-account").required().help("Bundled theme account id.")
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
        val service = ComposePostersService(FastComposeRunner(Workspace.detect().root))
        val results = try {
            service.buildAll(parsed, theme, outDir)
        } catch (error: IllegalArgumentException) {
            echo(error.message)
            throw ProgramResult(5)
        } catch (error: IllegalStateException) {
            echo(error.message)
            throw ProgramResult(4)
        }
        echo(
            "posters: ${results.joinToString(" · ") { "${it.kind.fileName} (${it.width}x${it.height})" }} " +
                "-> $outDir",
        )
    }
}
