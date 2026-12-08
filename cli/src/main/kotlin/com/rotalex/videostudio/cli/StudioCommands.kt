package com.rotalex.videostudio.cli

import com.github.ajalt.clikt.core.CliktCommand
import com.github.ajalt.clikt.core.ProgramResult
import com.rotalex.videostudio.core.data.Workspace

/**
 * `studio` command group (§10.1 `studio build/serve`).
 */
class StudioCommand : CliktCommand(name = "studio") {
    override fun run() = Unit
}

/**
 * `studio build` — builds the `:studio:web` distribution through the
 * workspace wrapper and prints the assets directory that `serve`
 * will publish.
 */
class StudioBuildCommand : CliktCommand(name = "build") {
    override fun run() {
        val root = Workspace.detect().root
        val result = try {
            StudioBuild.run(root) { command, directory ->
                ProcessBuilder(command)
                    .directory(directory.toFile())
                    .inheritIO()
                    .start()
                    .waitFor()
            }
        } catch (error: java.io.IOException) {
            echo("studio build could not start the Gradle wrapper: ${error.message}")
            throw ProgramResult(4)
        }
        when (result) {
            is StudioBuildResult.Success -> echo("studio web: ${result.assetsDir}")
            StudioBuildResult.MissingWrapper -> {
                echo("no Gradle wrapper found under $root; run studio build from a source checkout")
                throw ProgramResult(5)
            }
            is StudioBuildResult.BuildFailed -> {
                echo("studio build failed (Gradle exit ${result.exitCode})")
                throw ProgramResult(4)
            }
            StudioBuildResult.MissingDistribution -> {
                echo("studio build finished but the distribution has no index.html")
                throw ProgramResult(5)
            }
        }
    }
}
