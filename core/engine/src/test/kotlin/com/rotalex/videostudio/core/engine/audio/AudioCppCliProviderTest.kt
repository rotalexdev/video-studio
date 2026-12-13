package com.rotalex.videostudio.core.engine.audio

import com.rotalex.videostudio.core.domain.AsrRequest
import com.rotalex.videostudio.core.domain.HardwareDevice
import com.rotalex.videostudio.core.domain.TtsRequest
import io.mockk.every
import io.mockk.mockk
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

class AudioCppCliProviderTest {
    @TempDir
    lateinit var temp: Path

    private val voice = VoiceProfileLoader().loadBundled().first()

    private class StubRunnerProbe(
        var exitCode: Int = 0,
        var stdout: String = "",
        var stderr: String = "",
        val wavBytes: ByteArray? = null,
        var transcript: String? = null,
    ) {
        val commands = mutableListOf<List<String>>()

        val runner: CommandRunner = mockk<CommandRunner>().also { mock ->
            every { mock.run(any()) } answers {
                val command = firstArg<List<String>>()
                this@StubRunnerProbe.commands += command
                val outIndex = command.indexOf("-o").takeIf { it >= 0 } ?: command.indexOf("--out")
                val wav = this@StubRunnerProbe.wavBytes
                if (outIndex >= 0 && wav != null) {
                    Files.write(Path.of(command[outIndex + 1]), wav)
                }
                val textOutIndex = command.indexOf("--text-out")
                val transcriptText = this@StubRunnerProbe.transcript
                if (textOutIndex >= 0 && transcriptText != null) {
                    Files.writeString(Path.of(command[textOutIndex + 1]), transcriptText)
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

    private fun provider(
        runner: StubRunnerProbe,
        deviceIndex: Int? = null,
        threads: Int? = null,
    ): AudioCppCliProvider = AudioCppCliProvider(
        family = "kokoro_tts",
        modelPath = Path.of("/models/kokoro"),
        binary = Path.of("/fake/audiocpp_cli"),
        runner = runner.runner,
        backend = "cpu",
        deviceIndex = deviceIndex,
        threads = threads,
    )

    private fun argValue(command: List<String>, flag: String): String {
        val index = command.indexOf(flag)
        assertTrue(index >= 0, "missing $flag in $command")
        return command[index + 1]
    }

    @Test
    fun `tts builds the upstream argv and measures the wav`() {
        val wavBytes = sampleWav()
        val stub = StubRunnerProbe(wavBytes = wavBytes)
        val provider = provider(stub)

        val result = runBlocking {
            provider.synthesize(TtsRequest(text = "Hola mundo", voice = voice))
        }

        val command = stub.commands.single()
        assertEquals(Path.of("/fake/audiocpp_cli").toString(), command[0])
        assertEquals("tts", argValue(command, "--task"))
        assertEquals("kokoro_tts", argValue(command, "--family"))
        assertEquals(Path.of("/models/kokoro").toString(), argValue(command, "--model"))
        assertEquals("cpu", argValue(command, "--backend"))
        assertEquals("0", argValue(command, "--seed"))
        assertEquals("Hola mundo", argValue(command, "--text"))
        assertEquals("tongtong", argValue(command, "--voice-id"))
        assertTrue(argValue(command, "--out").isNotEmpty())
        assertFalse("--device" in command)
        assertFalse("--threads" in command)

        assertEquals("audiocpp", result.provider)
        assertEquals("kokoro_tts", result.model)
        assertEquals(sha256Hex(wavBytes), result.sha256)
        assertTrue(result.audio.contentEquals(wavBytes))
    }

    @Test
    fun `device and threads are emitted when configured`() {
        val stub = StubRunnerProbe(wavBytes = sampleWav())
        val provider = provider(stub, deviceIndex = 1, threads = 8)

        runBlocking {
            provider.synthesize(TtsRequest(text = "Hola", voice = voice, seed = 7))
        }

        val command = stub.commands.single()
        assertEquals("1", argValue(command, "--device"))
        assertEquals("8", argValue(command, "--threads"))
        assertEquals("7", argValue(command, "--seed"))
    }

    @Test
    fun `non-zero exit fails with stderr detail`() {
        val stub = StubRunnerProbe(exitCode = 2, stderr = "model not found")
        val provider = provider(stub)

        val error = assertFailsWith<IllegalStateException> {
            runBlocking { provider.synthesize(TtsRequest(text = "Hola", voice = voice)) }
        }

        assertTrue(error.message!!.contains("model not found"), error.message)
        assertTrue(error.message!!.contains("2"), error.message)
    }

    @Test
    fun `missing binary fails before running anything`() {
        val stub = StubRunnerProbe()
        val provider = AudioCppCliProvider(
            family = "kokoro_tts",
            modelPath = Path.of("/models/kokoro"),
            binary = null,
            runner = stub.runner,
        )

        val error = assertFailsWith<IllegalStateException> {
            runBlocking { provider.synthesize(TtsRequest(text = "Hola", voice = voice)) }
        }

        assertTrue(error.message!!.contains("not found"), error.message)
        assertTrue(stub.commands.isEmpty())
    }

    @Test
    fun `asr reads the transcript from the text-out file`() {
        val stub = StubRunnerProbe(stdout = "log noise", transcript = "hola mundo\n")
        val provider = provider(stub)

        val result = runBlocking {
            provider.transcribe(AsrRequest(audio = byteArrayOf(1, 2, 3)))
        }

        assertEquals("hola mundo", result.text)
        val command = stub.commands.single()
        assertEquals("asr", argValue(command, "--task"))
        assertEquals("es", argValue(command, "--language"))
        assertTrue(argValue(command, "--audio").isNotEmpty())
        assertTrue(argValue(command, "--text-out").isNotEmpty())
    }

    @Test
    fun `asr falls back to trimmed stdout when no text file is written`() {
        val stub = StubRunnerProbe(stdout = "  plain transcript  ")
        val provider = provider(stub)

        val result = runBlocking {
            provider.transcribe(AsrRequest(audio = byteArrayOf(1)))
        }

        assertEquals("plain transcript", result.text)
    }

    @Test
    fun `devices parser reads the upstream object schema`() {
        val devices = AudiocppDevices.parseDevices(
            """{"schema_version":1,"devices":[""" +
                """{"backend":"cuda","name":"CUDA0","description":"NVIDIA GeForce RTX 5090","type":"gpu"},""" +
                """{"backend":"cpu","name":"CPU","description":"AMD Ryzen 9","type":"cpu"}]}""",
        )

        assertEquals(
            listOf(
                HardwareDevice(name = "NVIDIA GeForce RTX 5090", kind = "gpu"),
                HardwareDevice(name = "AMD Ryzen 9", kind = "cpu"),
            ),
            devices,
        )
    }

    @Test
    fun `devices parser still tolerates a bare array`() {
        val devices = AudiocppDevices.parseDevices("""[{"name":"CUDA0","type":"gpu"}]""")

        assertEquals(listOf(HardwareDevice(name = "CUDA0", kind = "gpu")), devices)
    }
}
