package com.rotalex.videostudio.remote

import java.io.ByteArrayOutputStream
import java.nio.file.Files
import java.nio.file.Path
import java.util.zip.ZipInputStream
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

class JobBundleTest {

    @TempDir
    lateinit var temp: Path

    private fun spec() = JobSpec(
        id = "job-9",
        target = ExecutionTarget.Colab(ColabConfig(session = "demo", gpu = "T4")),
        command = listOf("video-studio", "render", "video", "scripts/demo.yaml"),
        inputs = listOf("scripts/demo.yaml", "audio/demo.wav"),
        outputs = listOf("out/**"),
    )

    @Test
    fun bundleIsDeterministicAndContainsJobFiles() {
        val root = temp.resolve("ws")
        Files.createDirectories(root.resolve("scripts"))
        Files.createDirectories(root.resolve("audio"))
        Files.writeString(root.resolve("scripts/demo.yaml"), "style: test\n")
        Files.writeString(root.resolve("audio/demo.wav"), "RIFFfake")

        val first = buildBundle(spec(), root, temp.resolve("a.zip"))
        val second = buildBundle(spec(), root, temp.resolve("b.zip"))

        assertEquals(first, second)
        val entries = mutableMapOf<String, ByteArray>()
        ZipInputStream(Files.newInputStream(temp.resolve("a.zip"))).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                entries[entry.name] = zip.readBytes()
            }
        }
        assertEquals(setOf("job.json", "run.sh", "bootstrap.sh", "scripts/demo.yaml", "audio/demo.wav"), entries.keys)
        assertTrue(entries.getValue("job.json").decodeToString().contains("\"job-9\""))
        assertTrue(entries.getValue("run.sh").decodeToString().contains("video-studio"))
        assertTrue(entries.getValue("bootstrap.sh").decodeToString().contains("unzip"))
    }

    @Test
    fun bundleRejectsEscapingInputs() {
        assertFailsWith<IllegalArgumentException> {
            buildBundle(spec().copy(inputs = listOf("../secret.txt")), temp, temp.resolve("x.zip"))
        }
    }

    @Test
    fun bundleRejectsMissingInputs() {
        assertFailsWith<IllegalArgumentException> {
            buildBundle(spec(), temp.resolve("empty"), temp.resolve("y.zip"))
        }
    }

    private fun buildBundle(spec: JobSpec, root: Path, out: Path): String {
        val stream = ByteArrayOutputStream()
        return BundleBuilder.build(spec, root, stream).also { Files.write(out, stream.toByteArray()) }
    }
}
