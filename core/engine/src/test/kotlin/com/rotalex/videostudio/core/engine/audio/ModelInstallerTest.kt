package com.rotalex.videostudio.core.engine.audio

import com.rotalex.videostudio.core.domain.ModelInstallFile
import com.rotalex.videostudio.core.domain.ModelInstallSpec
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

    private class StubRunner(
        var exitCode: Int = 0,
        var stderr: String = "",
        val fileContent: ByteArray = "fake-weights".encodeToByteArray(),
    ) : CommandRunner {
        val commands = mutableListOf<List<String>>()

        override fun run(command: List<String>): CommandOutcome {
            commands += command
            val rootIndex = command.indexOf("--models-root")
            if (rootIndex >= 0 && exitCode == 0) {
                val root = Path.of(command[rootIndex + 1])
                val target = root.resolve("pkg").resolve("model.gguf")
                Files.createDirectories(target.parent)
                Files.write(target, fileContent)
            }
            return CommandOutcome(exitCode = exitCode, stdout = "", stderr = stderr)
        }
    }

    private fun installer(runner: StubRunner): ModelInstaller = ModelInstaller(
        binary = Path.of("/fake/audiocpp_model_manager"),
        runner = runner,
    )

    @Test
    fun `install runs the manager argv and verifies spec hashes`() {
        val stub = StubRunner()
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
        val stub = StubRunner()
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
        val stub = StubRunner()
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
        val stub = StubRunner()

        val outcome = installer(stub).install("pkg-id", temp.resolve("models"))

        assertEquals(0, outcome.verifiedFiles)
        assertEquals(listOf("pkg/model.gguf"), outcome.files)
    }

    @Test
    fun `manager failure surfaces its stderr`() {
        val stub = StubRunner(exitCode = 3, stderr = "network down")

        val error = assertFailsWith<IllegalStateException> {
            installer(stub).install("pkg-id", temp.resolve("models"))
        }

        assertTrue(error.message!!.contains("network down"), error.message)
        assertTrue(error.message!!.contains("3"), error.message)
    }

    @Test
    fun `missing binary fails before running anything`() {
        val stub = StubRunner()
        val installer = ModelInstaller(binary = null, runner = stub)

        val error = assertFailsWith<IllegalStateException> {
            installer.install("pkg-id", temp.resolve("models"))
        }

        assertTrue(error.message!!.contains("not found"), error.message)
        assertTrue(stub.commands.isEmpty())
    }
}
