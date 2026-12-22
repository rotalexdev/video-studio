package com.rotalex.videostudio.cli

import com.github.ajalt.clikt.core.CliktCommand
import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.core.ProgramResult
import com.github.ajalt.clikt.parameters.arguments.argument
import com.github.ajalt.clikt.parameters.types.path
import java.nio.file.Files

class InspectCommand : CliktCommand(name = "inspect") {
    override fun help(context: Context): String = "Dump the detected workspace structure."

    private val path by argument("path").path()

    override fun run() {
        if (!Files.exists(path)) {
            echo("Path not found: $path")
            throw ProgramResult(5)
        }
        echo("path: ${path.toAbsolutePath()}")
        echo("type: ${if (Files.isDirectory(path)) "directory" else "file"}")
        echo("size: ${Files.size(path)} bytes")
        if (Files.isRegularFile(path)) {
            val lines = runCatching {
                Files.lines(path).use { it.count() }
            }.getOrDefault(0L)
            echo("lines: $lines")
        }
    }
}
