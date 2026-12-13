package com.rotalex.videostudio.core.engine.audio

import com.rotalex.videostudio.core.domain.ModelInstallFile
import com.rotalex.videostudio.core.domain.ModelInstallSpec
import io.mockk.every
import io.mockk.mockk
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

class ModelInstallerTest {
    @TempDir
    lateinit var temp: Path

    private class StubRunnerProbe(
        var exitCode: Int = 0,
        var stderr: String = "",
        val fileContent: ByteArray = "fake-weights".encodeToByteArray(),
    ) {
        val commands = mutableListOf<List<String>>()

        val runner: CommandRunner = mockk<CommandRunner>().also { mock ->
            every { mock.run(any()) } answers {
                val command = firstArg<List<String>>()
                this@StubRunnerProbe.commands += command
                val rootIndex = command.indexOf("--models-root")
                if (rootIndex >= 0 && this@StubRunnerProbe.exitCode == 0) {
                    val root = Path.of(command[rootIndex + 1])
                    val target = root.resolve("pkg").resolve("model.gguf")
                    Files.createDirectories(target.parent)
                    Files.write(target, this@StubRunnerProbe.fileContent)
                }
                CommandOutcome(
                    exitCode = this@StubRunnerProbe.exitCode,
                    stdout = "",
                    stderr = this@StubRunnerProbe.stderr,
                )
            }
        }
    }

    private fun installer(probe: StubRunnerProbe): ModelInstaller = ModelInstaller(
        binary = Path.of("/fake/audiocpp_model_manager"),
        runner = probe.runner,
    )

    @Test
    fun `install runs the manager argv and verifies spec hashes`() {
        val stub = StubRunnerProbe()
        val root = temp.resolve("models")
        val spec = ModelInstallSpec(
            files = listOf(
                ModelInstallFile(
                    path = "pkg/model.gguf",
                    sha256 = sha256Hex("fake-weights".encodeToByteArray()),
                ),
            ),
        )

        val outcome = installer(stub).install("pkg-id", root, spec)

        val command = stub.commands.single()
        assertEquals(Path.of("/fake/audiocpp_model_manager").toString(), command[0])
        assertEquals(listOf("install", "pkg-id", "--models-root", root.toString()), command.drop(1))
        assertEquals("pkg-id", outcome.packageId)
        assertEquals(root.toString(), outcome.modelsRoot)
        assertEquals(1, outcome.verifiedFiles)
        assertEquals(listOf("pkg/model.gguf"), outcome.files)
    }

    @Test
    fun `sha mismatch fails verification`() {
        val stub = StubRunnerProbe()
        val spec = ModelInstallSpec(
            files = listOf(ModelInstallFile(path = "pkg/model.gguf", sha256 = "0".repeat(64))),
        )

        val error = assertFailsWith<IllegalStateException> {
            installer(stub).install("pkg-id", temp.resolve("models"), spec)
        }

        assertTrue(error.message!!.contains("sha256"), error.message)
        assertTrue(error.message!!.contains("pkg/model.gguf"), error.message)
    }

    @Test
    fun `missing installed file fails verification`() {
        val stub = StubRunnerProbe()
        val spec = ModelInstallSpec(
            files = listOf(ModelInstallFile(path = "pkg/absent.gguf", sha256 = "0".repeat(64))),
        )

        val error = assertFailsWith<IllegalStateException> {
            installer(stub).install("pkg-id", temp.resolve("models"), spec)
        }

        assertTrue(error.message!!.contains("missing"), error.message)
    }

    @Test
    fun `without a spec the outcome discovers files without verifying`() {
        val stub = StubRunnerProbe()

        val outcome = installer(stub).install("pkg-id", temp.resolve("models"))

        assertEquals(0, outcome.verifiedFiles)
        assertEquals(listOf("pkg/model.gguf"), outcome.files)
    }

    @Test
    fun `manager failure surfaces its stderr`() {
        val stub = StubRunnerProbe(exitCode = 3, stderr = "network down")

        val error = assertFailsWith<IllegalStateException> {
            installer(stub).install("pkg-id", temp.resolve("models"))
        }

        assertTrue(error.message!!.contains("network down"), error.message)
        assertTrue(error.message!!.contains("3"), error.message)
    }

    @Test
    fun `missing binary fails before running anything`() {
        val stub = StubRunnerProbe()
        val installer = ModelInstaller(binary = null, runner = stub.runner)

        val error = assertFailsWith<IllegalStateException> {
            installer.install("pkg-id", temp.resolve("models"))
        }

        assertTrue(error.message!!.contains("not found"), error.message)
        assertTrue(stub.commands.isEmpty())
    }
}
