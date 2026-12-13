package com.rotalex.videostudio.core.engine.audio

import com.rotalex.videostudio.core.domain.AsrRequest
import com.rotalex.videostudio.core.domain.TtsRequest
import io.mockk.any
import io.mockk.every
import io.mockk.mockk
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

class ZaiCliProviderTest {
    @TempDir
    lateinit var temp: Path

    private val voice = VoiceProfileLoader().loadBundled().first()

    private class StubRunnerProbe(
        var exitCode: Int = 0,
        var stdout: String = "",
        var stderr: String = "",
        val wavBytes: ByteArray? = null,
    ) {
        val commands = mutableListOf<List<String>>()

        val runner: CommandRunner = mockk<CommandRunner> {
            every { run(any()) } answers {
                val command = firstArg<List<String>>()
                this@StubRunnerProbe.commands += command
                val outIndex = command.indexOf("-o")
                val wav = this@StubRunnerProbe.wavBytes
                if (outIndex >= 0 && wav != null) {
                    Files.write(Path.of(command[outIndex + 1]), wav)
                }
                CommandOutcome(
                    exitCode = this@StubRunnerProbe.exitCode,
                    stdout = this@StubRunnerProbe.stdout,
                    stderr = this@StubRunnerProbe.stderr,
                )
            }
        }
    }

    private fun sampleWav(): ByteArray = runBlocking {
        MockProvider(listOf(voice)).synthesize(
            TtsRequest(text = "Hola mundo esto es una prueba", voice = voice),
        ).audio
    }

    @Test
    fun `tts invokes the legacy argv and measures the produced wav`() {
        val wavBytes = sampleWav()
        val stub = StubRunnerProbe(wavBytes = wavBytes)
        val provider = ZaiCliProvider(binary = Path.of("/fake/z-ai"), runner = stub.runner)
        val expectedFile = temp.resolve("expected.wav")
        Files.write(expectedFile, wavBytes)
        val expectedDuration = WavAnalyzer().analyze(expectedFile).durationS

        val result = runBlocking {
            provider.synthesize(TtsRequest(text = "Hola mundo", voice = voice))
        }

        val command = stub.commands.single()
        assertEquals(12, command.size)
        assertEquals(Path.of("/fake/z-ai").toString(), command[0])
        assertEquals("tts", command[1])
        assertEquals("-i", command[2])
        assertEquals("Hola mundo", command[3])
        assertEquals("-o", command[4])
        assertEquals("-v", command[6])
        assertEquals("tongtong", command[7])
        assertEquals("-s", command[8])
        assertEquals("1.5", command[9])
        assertEquals("-f", command[10])
        assertEquals("wav", command[11])

        assertEquals("zai", result.provider)
        assertEquals("tongtong", result.model)
        assertEquals(sha256Hex(wavBytes), result.sha256)
        assertEquals(expectedDuration, result.durationS)
        assertTrue(result.audio.contentEquals(wavBytes))
    }

    @Test
    fun `tts speed override reaches the argv`() {
        val stub = StubRunnerProbe(wavBytes = sampleWav())
        val provider = ZaiCliProvider(binary = Path.of("/fake/z-ai"), runner = stub.runner)

        runBlocking {
            provider.synthesize(TtsRequest(text = "Hola", voice = voice, speed = 1.2))
        }

        assertEquals("1.2", stub.commands.single()[9])
    }

    @Test
    fun `non-zero exit fails with the stderr detail`() {
        val stub = StubRunnerProbe(exitCode = 3, stderr = "boom failure")
        val provider = ZaiCliProvider(binary = Path.of("/fake/z-ai"), runner = stub.runner)

        val error = assertFailsWith<IllegalStateException> {
            runBlocking { provider.synthesize(TtsRequest(text = "Hola", voice = voice)) }
        }

        assertTrue(error.message!!.contains("boom failure"), error.message)
        assertTrue(error.message!!.contains("3"), error.message)
    }

    @Test
    fun `rate limit output is surfaced in the failure`() {
        val stub = StubRunnerProbe(exitCode = 1, stderr = "429 Too Many Requests")
        val provider = ZaiCliProvider(binary = Path.of("/fake/z-ai"), runner = stub.runner)

        val error = assertFailsWith<IllegalStateException> {
            runBlocking { provider.synthesize(TtsRequest(text = "Hola", voice = voice)) }
        }

        assertTrue(error.message!!.contains("429"), error.message)
    }

    @Test
    fun `missing binary fails before running anything`() {
        val stub = StubRunnerProbe()
        val provider = ZaiCliProvider(binary = null, runner = stub.runner)

        val error = assertFailsWith<IllegalStateException> {
            runBlocking { provider.synthesize(TtsRequest(text = "Hola", voice = voice)) }
        }

        assertTrue(error.message!!.contains("not found"), error.message)
        assertTrue(stub.commands.isEmpty())
    }

    @Test
    fun `asr parses the json object from stdout`() {
        val stub = StubRunnerProbe(stdout = "noise {\"text\":\"hola mundo\"} tail")
        val provider = ZaiCliProvider(binary = Path.of("/fake/z-ai"), runner = stub.runner)

        val result = runBlocking {
            provider.transcribe(AsrRequest(audio = byteArrayOf(1, 2, 3)))
        }

        assertEquals("hola mundo", result.text)
        assertEquals("es", result.language)
        val command = stub.commands.single()
        assertEquals("asr", command[1])
        assertEquals("-f", command[2])
    }

    @Test
    fun `asr falls back to result field and empty text on garbage`() {
        val stub = StubRunnerProbe(stdout = "{\"result\":\"fallback text\"}")
        val provider = ZaiCliProvider(binary = Path.of("/fake/z-ai"), runner = stub.runner)

        val fallback = runBlocking {
            provider.transcribe(AsrRequest(audio = byteArrayOf(1)))
        }
        stub.stdout = "no json here"
        val garbage = runBlocking {
            provider.transcribe(AsrRequest(audio = byteArrayOf(1)))
        }

        assertEquals("fallback text", fallback.text)
        assertEquals("", garbage.text)
    }
}
