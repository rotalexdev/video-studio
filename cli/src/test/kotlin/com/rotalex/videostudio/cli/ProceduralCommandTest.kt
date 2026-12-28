package com.rotalex.videostudio.cli

import com.github.ajalt.clikt.testing.test
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ProceduralCommandTest {
    @TempDir
    lateinit var temp: Path

    @Test
    fun helpListsPresets() {
        val result = videoStudioRoot().test(listOf("audio", "procedural", "--help"))
        assertEquals(0, result.statusCode, result.stdout + result.stderr)
        assertTrue(result.stdout.contains("pulse"), result.stdout)
        assertTrue(result.stdout.contains("sfx-sweep"), result.stdout)
    }

    @Test
    fun successWritesExactWavAndJsonReport() {
        val out = temp.resolve("bed.wav")
        val plain =
            videoStudioRoot().test(
                listOf(
                    "audio",
                    "procedural",
                    "--preset",
                    "pulse",
                    "--seed",
                    "7",
                    "--duration",
                    "0.5",
                    "--out",
                    out.toString(),
                ),
            )
        assertEquals(0, plain.statusCode, plain.stdout + plain.stderr)
        assertTrue(Files.isRegularFile(out))
        assertEquals(44L + 24000L * 4L, Files.size(out))

        val outJson = temp.resolve("bed-json.wav")
        val json =
            videoStudioRoot().test(
                listOf(
                    "audio",
                    "procedural",
                    "--preset",
                    "pulse",
                    "--seed",
                    "7",
                    "--duration",
                    "0.5",
                    "--out",
                    outJson.toString(),
                    "--json",
                ),
            )
        assertEquals(0, json.statusCode, json.stdout + json.stderr)
        assertTrue(json.stdout.contains("\"preset\": \"pulse\""), json.stdout)
        assertTrue(json.stdout.contains("\"seed\": 7"), json.stdout)
        assertTrue(json.stdout.contains("\"frames\": 24000"), json.stdout)
        assertTrue(json.stdout.contains("\"peakDbfs\""), json.stdout)
        assertTrue(json.stdout.contains("\"rmsDbfs\""), json.stdout)
        assertTrue(Regex("\"sha256\": \"[0-9a-f]{64}\"").containsMatchIn(json.stdout), json.stdout)
        assertTrue(Files.readAllBytes(out).contentEquals(Files.readAllBytes(outJson)))
    }

    @Test
    fun unknownPresetExitsFiveWithoutWriting() {
        val out = temp.resolve("nope.wav")
        val result =
            videoStudioRoot().test(
                listOf("audio", "procedural", "--preset", "nope", "--out", out.toString()),
            )
        assertEquals(5, result.statusCode, result.stdout + result.stderr)
        assertFalse(Files.exists(out))
    }

    @Test
    fun existingOutputRefusedWithoutForceAndOverwrittenWithIt() {
        val out = temp.resolve("bed.wav")
        Files.writeString(out, "sentinel")
        val refused =
            videoStudioRoot().test(
                listOf(
                    "audio",
                    "procedural",
                    "--preset",
                    "pulse",
                    "--duration",
                    "0.5",
                    "--out",
                    out.toString(),
                ),
            )
        assertEquals(5, refused.statusCode, refused.stdout + refused.stderr)
        assertEquals("sentinel", Files.readString(out))

        val forced =
            videoStudioRoot().test(
                listOf(
                    "audio",
                    "procedural",
                    "--preset",
                    "pulse",
                    "--duration",
                    "0.5",
                    "--out",
                    out.toString(),
                    "--force",
                ),
            )
        assertEquals(0, forced.statusCode, forced.stdout + forced.stderr)
        assertFalse(Files.readAllBytes(out).contentEquals("sentinel".toByteArray(Charsets.UTF_8)))
        assertEquals(44L + 24000L * 4L, Files.size(out))
    }
}
