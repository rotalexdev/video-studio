package com.rotalex.videostudio.remote

import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.ByteArrayOutputStream
import java.nio.file.Files
import java.nio.file.Path
import java.util.zip.ZipInputStream
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class JobBundleEdgeTest {
    @TempDir
    lateinit var temp: Path

    private fun spec(
        inputs: List<String> = listOf("scripts/demo.yaml"),
        env: Map<String, String> = emptyMap(),
        command: List<String> = listOf("video-studio", "render"),
    ): JobSpec =
        JobSpec(
            id = "job-edge",
            target = ExecutionTarget.Colab(ColabConfig(session = "demo", gpu = "T4")),
            command = command,
            inputs = inputs,
            outputs = listOf("out/**"),
            env = env,
        )

    private fun bundleEntries(
        spec: JobSpec,
        root: Path,
    ): Map<String, String> {
        val stream = ByteArrayOutputStream()
        BundleBuilder.build(spec, root, stream)
        val bytes = stream.toByteArray()
        val entries = mutableMapOf<String, String>()
        ZipInputStream(bytes.inputStream()).use { zip ->
            var entry = zip.nextEntry
            while (entry != null) {
                entries[entry.name] = zip.readBytes().decodeToString()
                entry = zip.nextEntry
            }
        }
        return entries
    }

    private fun workspace(): Path {
        val root = temp.resolve("ws")
        Files.createDirectories(root.resolve("scripts"))
        Files.writeString(root.resolve("scripts/demo.yaml"), "style: test\n")
        return root
    }

    @Test
    fun sha256HexMatchesKnownVectors() {
        assertEquals(
            "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855",
            sha256Hex(ByteArray(0)),
        )
        assertEquals(
            "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
            sha256Hex("abc".toByteArray()),
        )
    }

    @Test
    fun bundleRejectsAbsoluteInputs() {
        val failure =
            assertFailsWith<IllegalArgumentException> {
                bundleEntries(spec(inputs = listOf("/etc/passwd")), workspace())
            }
        val message = failure.message ?: ""
        assertTrue(message.contains("workspace-relative"), message)
    }

    @Test
    fun runScriptSortsEnvAndShellQuotesValues() {
        val env = mapOf("TOKEN" to "a'b", "AAA" to "first")
        val entries =
            bundleEntries(
                spec(env = env, command = listOf("echo", "hello world")),
                workspace(),
            )

        val run = entries.getValue("run.sh")
        assertTrue(run.contains("export AAA='first'"), run)
        assertTrue(run.contains("export TOKEN='a'\\''b'"), run)
        assertTrue(run.indexOf("export AAA") < run.indexOf("export TOKEN"), run)
        assertTrue(run.contains("'echo' 'hello world'"), run)
    }
}
