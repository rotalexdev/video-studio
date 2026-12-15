package com.rotalex.videostudio.cli

import com.github.ajalt.clikt.core.CoreCliktCommand
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class CommandTreeTest {
    private val root = videoStudioRoot()

    private fun walk(
        command: CoreCliktCommand,
        prefix: String = "",
    ): List<Pair<String, CoreCliktCommand>> {
        val path = if (prefix.isEmpty()) command.commandName else "$prefix ${command.commandName}"
        return listOf(path to command) + command.registeredSubcommands().flatMap { walk(it, path) }
    }

    @Test
    fun `root is the video-studio command with the expected top-level groups`() {
        assertEquals("video-studio", root.commandName)

        val topLevel = root.registeredSubcommands().map { it.commandName }
        val expectedTopLevel =
            listOf(
                "version",
                "init",
                "doctor",
                "inspect",
                "config",
                "account",
                "script",
                "bible",
                "board",
                "status",
                "pipeline",
                "audio",
                "voice",
                "render",
                "captions",
                "publish",
                "covers",
                "posters",
                "serve",
                "studio",
                "remote",
                "job",
                "radar",
                "tui",
                "manual",
                )
        for (expected in expectedTopLevel) {
            assertTrue(expected in topLevel, "missing top-level command: $expected")
        }
    }

    @Test
    fun `sibling command names are unique at every level`() {
        fun check(command: CoreCliktCommand) {
            val names = command.registeredSubcommands().map { it.commandName }
            assertEquals(
                names.size,
                names.distinct().size,
                "duplicate subcommands under ${command.commandName}: $names",
            )
            command.registeredSubcommands().forEach(::check)
        }
        check(root)
    }

    @Test
    fun `every command in the tree has a unique non-blank path`() {
        val all = walk(root)
        assertTrue(all.size >= 60, "expected a substantial tree, got ${all.size} commands")
        val paths = all.map { it.first }
        assertEquals(paths.size, paths.distinct().size, "duplicate command paths")
        for ((path, command) in all) {
            assertTrue(command.commandName.isNotBlank(), "blank command name at $path")
            assertTrue(path.startsWith("video-studio"), "unexpected path root: $path")
        }
    }

    @Test
    fun `known groups expose their leaf commands`() {
        val paths = walk(root).map { it.first }.toSet()
        for (expected in listOf(
            "video-studio config list",
            "video-studio config get",
            "video-studio account add",
            "video-studio account clone",
            "video-studio script validate",
            "video-studio audio tts",
            "video-studio render plan",
            "video-studio render gestor",
            "video-studio pipeline pre-render",
            "video-studio voice check",
            "video-studio format fatigue",
        )) {
            assertTrue(expected in paths, "missing command path: $expected")
        }
    }
}
