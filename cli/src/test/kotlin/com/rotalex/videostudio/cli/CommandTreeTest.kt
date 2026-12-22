package com.rotalex.videostudio.cli

import com.github.ajalt.clikt.core.CoreCliktCommand
import com.github.ajalt.clikt.testing.test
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

    private fun renderedHelp(args: String): String = root.test(args).stdout

    private fun listedShortHelps(stdout: String): Map<String, String> {
        val lines = stdout.lines()
        val start = lines.indexOfFirst { it.trim() == "Commands:" }
        if (start < 0) return emptyMap()
        val listed = mutableMapOf<String, String>()
        for (line in lines.drop(start + 1)) {
            val match = Regex("""^\s+(\S+)\s{2,}(.*\S)\s*$""").find(line) ?: continue
            listed[match.groupValues[1]] = match.groupValues[2].trim()
        }
        return listed
    }

    private fun ownHelpText(stdout: String): String {
        val lines = stdout.lines()
        val usageIndex = lines.indexOfFirst { it.startsWith("Usage:") }
        if (usageIndex < 0) return ""
        val paragraphs = lines.drop(usageIndex + 1).dropWhile { it.isBlank() }
        val sectionHeaders = setOf("Options:", "Arguments:", "Commands:")
        val collected = mutableListOf<String>()
        for (line in paragraphs) {
            val trimmed = line.trim()
            if (trimmed.isEmpty() || trimmed in sectionHeaders) break
            collected += trimmed
        }
        return collected.joinToString(" ")
    }

    @Test
    fun `every command in the tree declares help text`() {
        val all = walk(root)
        assertEquals(118, all.size, "tree size changed; update the help inventory")

        val listings = mutableMapOf<String, Map<String, String>>()

        fun listingFor(parentPath: String): Map<String, String> =
            listings.getOrPut(parentPath) {
                val args = parentPath.removePrefix("video-studio").trim()
                val stdout = if (args.isEmpty()) renderedHelp("--help") else renderedHelp("$args --help")
                listedShortHelps(stdout)
            }

        val missing = mutableListOf<String>()
        for ((path, command) in all) {
            val shortHelp =
                if (path == "video-studio") {
                    ownHelpText(renderedHelp("--help"))
                } else {
                    val parentPath = path.substringBeforeLast(' ', missingDelimiterValue = "")
                    listingFor(parentPath)[command.commandName]
                }
            if (shortHelp.isNullOrBlank() || shortHelp == command.commandName) {
                missing += path
            }
        }
        assertTrue(missing.isEmpty(), "commands without help text:\n" + missing.joinToString("\n"))
    }

    @Test
    fun `root help shows its description`() {
        val result = root.test("--help")

        assertEquals(0, result.statusCode)
        assertTrue(
            result.stdout.contains(
                "Video pipeline CLI: accounts, scripts, rendering, studio server and analysis tools.",
            ),
            result.stdout,
        )
    }

    @Test
    fun `deep leaf help shows its description`() {
        val result = root.test("account validate --help")

        assertEquals(0, result.statusCode)
        assertTrue(
            result.stdout.contains("Validate an account bundle against its bible."),
            result.stdout,
        )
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
