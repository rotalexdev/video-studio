package com.rotalex.videostudio.core.engine.render

import com.rotalex.videostudio.core.domain.Beat
import com.rotalex.videostudio.core.domain.PosterKind
import com.rotalex.videostudio.core.domain.Script
import com.rotalex.videostudio.core.engine.audio.CommandOutcome
import com.rotalex.videostudio.core.engine.audio.CommandRunner
import io.mockk.every
import io.mockk.mockk
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

class ComposePostersServiceTest {

    @TempDir
    lateinit var temp: Path

    private val theme = ThemeTokensLoader().loadBundled("mentalidad_feroz")

    private fun script(): Script = Script(
        style = "stat-rush",
        account = "mentalidad_feroz",
        duration = 4.0,
        topic = "Datos",
        beats = listOf(
            Beat(
                id = "hook",
                role = "Hook",
                tIn = 0.0,
                tOut = 2.5,
                onText = "EL 92% SE EVAPORA EN 48 HORAS",
                voice = "El noventa y dos por ciento abandona antes temprano",
            ),
            Beat(
                id = "cta",
                role = "CTA",
                tIn = 2.5,
                tOut = 4.0,
                voice = "Elegí un número y registralo hoy. Guardalo.",
            ),
        ),
    )

    private inner class StubRunnerProbe {
        val commands = mutableListOf<List<String>>()

        val runner: CommandRunner = mockk<CommandRunner>().also { mock ->
            every { mock.run(any()) } answers {
                val command = firstArg<List<String>>()
                this@StubRunnerProbe.commands += command
                val outDir = Path.of(command[command.indexOf("-o") + 1])
                val density = command[command.indexOf("--density") + 1].toInt()
                val size = command[command.indexOf("--size") + 1].split("x")
                val width = size[0].toInt() * density
                val height = size[1].toInt() * density
                Files.createDirectories(outDir)
                Files.write(outDir.resolve("poster.png"), pngBytes(width, height))
                CommandOutcome(exitCode = 0, stdout = "{}", stderr = "")
            }
        }
    }

    private fun pngBytes(width: Int, height: Int): ByteArray {
        val buffer = ByteBuffer.allocate(33).order(ByteOrder.BIG_ENDIAN)
        buffer.put(byteArrayOf(137.toByte(), 80, 78, 71, 13, 10, 26, 10))
        buffer.putInt(13)
        buffer.put("IHDR".encodeToByteArray())
        buffer.putInt(width)
        buffer.putInt(height)
        buffer.put(byteArrayOf(8, 2, 0, 0, 0))
        buffer.putInt(0)
        return buffer.array()
    }

    @Test
    fun `renderKind writes the canonical png through the runner`() {
        val stub = StubRunnerProbe()
        val service = ComposePostersService(
            FastComposeRunner(
                workspaceRoot = temp,
                envFastComposeBin = "/fake/fast-compose",
                pathEntries = emptyList(),
                runner = stub.runner,
            ),
        )
        val outDir = temp.resolve("out")

        val result = service.renderKind(
            PosterKind.COVER_STATEMENT,
            service.fieldsFor(PosterKind.COVER_STATEMENT, script(), theme),
            ThemeTokensLoader.posterRoles(theme),
            outDir,
        )

        assertEquals(PosterKind.COVER_STATEMENT, result.kind)
        assertEquals(outDir.resolve("cover-statement.png").toString(), result.path)
        assertEquals(1080, result.width)
        assertEquals(1920, result.height)
        assertTrue(Files.isRegularFile(Path.of(result.path)))
        assertEquals(1, stub.commands.count { it.getOrNull(1) == "render" })
    }

    @Test
    fun `quote poster renders square through the runner`() {
        val stub = StubRunnerProbe()
        val service = ComposePostersService(
            FastComposeRunner(
                workspaceRoot = temp,
                envFastComposeBin = "/fake/fast-compose",
                pathEntries = emptyList(),
                runner = stub.runner,
            ),
        )

        val result = service.renderKind(
            PosterKind.QUOTE_POSTER,
            service.fieldsFor(PosterKind.QUOTE_POSTER, script(), theme),
            ThemeTokensLoader.posterRoles(theme),
            temp.resolve("out"),
        )

        assertEquals(1080, result.width)
        assertEquals(1080, result.height)
    }

    @Test
    fun `stat hero fields parse value percent and label`() {
        val service = ComposePostersService(
            FastComposeRunner(
                workspaceRoot = temp,
                envFastComposeBin = "/fake/fast-compose",
                pathEntries = emptyList(),
                runner = StubRunnerProbe().runner,
            ),
        )

        val fields = service.fieldsFor(PosterKind.STAT_HERO, script(), theme)

        assertEquals("92", fields["value"])
        assertEquals("%", fields["suffix"])
        assertEquals("92", fields["percent"])
        assertTrue(fields["label"]!!.contains("EVAPORA", ignoreCase = true))
    }

    @Test
    fun `missing binary fails loudly`() {
        val service = ComposePostersService(
            FastComposeRunner(
                workspaceRoot = temp,
                envFastComposeBin = null,
                pathEntries = emptyList(),
                runner = StubRunnerProbe().runner,
            ),
        )

        assertFailsWith<IllegalStateException> {
            service.renderKind(
                PosterKind.COVER_STATEMENT,
                service.fieldsFor(PosterKind.COVER_STATEMENT, script(), theme),
                ThemeTokensLoader.posterRoles(theme),
                temp.resolve("out"),
            )
        }
    }
}
