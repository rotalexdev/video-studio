package com.rotalex.videostudio.core.engine.audio

import com.rotalex.videostudio.core.domain.AsrRequest
import com.rotalex.videostudio.core.domain.AsrResult
import com.rotalex.videostudio.core.domain.TtsRequest
import com.rotalex.videostudio.core.domain.TtsResult
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import java.nio.file.Files
import java.nio.file.Path
import java.util.Locale
import java.util.concurrent.CancellationException
import java.util.concurrent.TimeUnit

/**
 * One finished external command execution.
 */
data class CommandOutcome(
    val exitCode: Int,
    val stdout: String,
    val stderr: String,
)

/**
 * Runs external commands. Production uses [ProcessCommandRunner];
 * tests inject a stub that pins the exact argv contract.
 */
fun interface CommandRunner {
    fun run(command: List<String>): CommandOutcome
}

/**
 * [CommandRunner] backed by [ProcessBuilder], streaming output through
 * temp files so a chatty child cannot deadlock on a full pipe buffer.
 * Interrupting the calling thread destroys the child process and
 * surfaces as [CancellationException] (strict-engine Phase 4).
 */
class ProcessCommandRunner(
    private val timeoutSeconds: Long = 120,
) : CommandRunner {
    override fun run(command: List<String>): CommandOutcome {
        val stdoutFile = Files.createTempFile("provider-out-", ".txt")
        val stderrFile = Files.createTempFile("provider-err-", ".txt")
        try {
            val process =
                ProcessBuilder(command)
                    .redirectOutput(stdoutFile.toFile())
                    .redirectError(stderrFile.toFile())
                    .start()
            val finished =
                try {
                    process.waitFor(timeoutSeconds, TimeUnit.SECONDS)
                } catch (error: InterruptedException) {
                    // Real cancellation (strict-engine Phase 4): never leak the child.
                    process.destroyForcibly()
                    Thread.currentThread().interrupt()
                    throw CancellationException("command interrupted: ${command.firstOrNull()}")
                }
            if (!finished) {
                process.destroyForcibly()
                throw IllegalStateException(
                    "command timed out after ${timeoutSeconds}s: ${command.firstOrNull()}",
                )
            }
            return CommandOutcome(
                exitCode = process.exitValue(),
                stdout = Files.readString(stdoutFile),
                stderr = Files.readString(stderrFile),
            )
        } finally {
            Files.deleteIfExists(stdoutFile)
            Files.deleteIfExists(stderrFile)
        }
    }
}

/**
 * Legacy-parity provider over the `z-ai` CLI.
 *
 * TTS runs `z-ai tts -i <text> -o <wav> -v <voice> -s <speed> -f wav`;
 * ASR runs `z-ai asr -f <wav>` and parses the JSON object in stdout
 * (`text`, then `result`). The binary resolves from `ZAI_BIN` when set,
 * else from PATH. There is no silent fallback to another provider.
 */
class ZaiCliProvider(
    binary: Path? = locateDefaultBinary(),
    runner: CommandRunner? = null,
    timeoutSeconds: Long = 120,
) : TtsPort,
    AsrPort {
    private val resolvedBinary: Path? = binary
    private val commandRunner: CommandRunner = runner ?: ProcessCommandRunner(timeoutSeconds)

    override suspend fun synthesize(req: TtsRequest): TtsResult {
        val bin =
            resolvedBinary
                ?: throw IllegalStateException("z-ai binary not found on PATH or ZAI_BIN")
        val output = Files.createTempFile("zai-tts-", ".wav")
        try {
            val command =
                listOf(
                    bin.toString(),
                    "tts",
                    "-i",
                    req.text,
                    "-o",
                    output.toString(),
                    "-v",
                    req.voice.voiceId,
                    "-s",
                    AudioKeys.speed(req).toString(),
                    "-f",
                    "wav",
                )
            val outcome = commandRunner.run(command)
            if (outcome.exitCode != 0) throw failure(outcome, "tts")
            val audio = Files.readAllBytes(output)
            val stats = WavAnalyzer().analyze(output)
            return TtsResult(
                provider = PROVIDER_ID,
                model = req.model ?: req.voice.voiceId,
                seed = AudioKeys.seed(req),
                sha256 = sha256Hex(audio),
                durationS = stats.durationS,
                metrics =
                    mapOf(
                        "format" to req.format,
                        "sampleRate" to stats.rate.toString(),
                        "words" to wordCount(req.text).toString(),
                    ),
                audio = audio,
            )
        } finally {
            Files.deleteIfExists(output)
        }
    }

    override suspend fun transcribe(req: AsrRequest): AsrResult {
        val bin =
            resolvedBinary
                ?: throw IllegalStateException("z-ai binary not found on PATH or ZAI_BIN")
        val input = Files.createTempFile("zai-asr-", ".wav")
        try {
            Files.write(input, req.audio)
            val outcome = commandRunner.run(listOf(bin.toString(), "asr", "-f", input.toString()))
            if (outcome.exitCode != 0) throw failure(outcome, "asr")
            return AsrResult(text = parseAsrText(outcome.stdout), language = req.language)
        } finally {
            Files.deleteIfExists(input)
        }
    }

    private fun failure(
        outcome: CommandOutcome,
        operation: String,
    ): IllegalStateException {
        val detail = outcome.stderr.ifBlank { outcome.stdout }.trim()
        val rateLimited =
            detail.contains("429") ||
                detail.lowercase(Locale.ROOT).contains("rate")
        val prefix =
            if (rateLimited) {
                "z-ai $operation rate limited (exit ${outcome.exitCode}): "
            } else {
                "z-ai $operation failed (exit ${outcome.exitCode}): "
            }
        return IllegalStateException(prefix + detail.take(200))
    }

    private fun parseAsrText(stdout: String): String {
        val start = stdout.indexOf('{')
        val end = stdout.lastIndexOf('}')
        if (start < 0 || end <= start) return ""
        val root =
            try {
                Json.parseToJsonElement(stdout.substring(start, end + 1)) as? JsonObject
            } catch (error: SerializationException) {
                return ""
            } ?: return ""
        return root.stringField("text").ifEmpty { root.stringField("result") }
    }

    private fun wordCount(text: String): Int =
        text
            .trim()
            .split(WHITESPACE)
            .filter { it.isNotEmpty() }
            .size

    private fun JsonObject?.stringField(name: String): String = ((this?.get(name)) as? JsonPrimitive)?.contentOrNull.orEmpty()

    private companion object {
        const val PROVIDER_ID = "zai"
        val WHITESPACE = Regex("\\s+")

        fun locateDefaultBinary(): Path? =
            BinaryLocator.locate(
                "z-ai",
                configuredPath =
                    System
                        .getenv("ZAI_BIN")
                        ?.takeIf { it.isNotBlank() }
                        ?.let { Path.of(it) },
            )
    }
}
