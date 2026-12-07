package com.rotalex.videostudio.core.engine.audio

import com.rotalex.videostudio.core.domain.AsrRequest
import com.rotalex.videostudio.core.domain.AsrResult
import com.rotalex.videostudio.core.domain.TtsRequest
import com.rotalex.videostudio.core.domain.TtsResult
import java.nio.file.Files
import java.nio.file.Path

/**
 * Local audio.cpp provider over `audiocpp_cli`.
 *
 * TTS runs `--task tts --family <family> --model <path> --backend
 * <backend> [--device <n>] [--threads <n>] --seed <n> --text <text>
 * --voice-id <voice> --out <wav>`; ASR runs the same selectors with
 * `--task asr --audio <wav> --language <lang> --text-out <txt>` and the
 * transcript is read from that file (stdout is only a fallback). The
 * binary resolves from `AUDIOCPP_CLI` when set, else from PATH. There
 * is no silent fallback to another provider.
 */
class AudioCppCliProvider(
    private val family: String,
    private val modelPath: Path,
    binary: Path? = locateDefaultBinary(),
    runner: CommandRunner? = null,
    timeoutSeconds: Long = 600,
    private val backend: String = "cpu",
    private val deviceIndex: Int? = null,
    private val threads: Int? = null,
) : TtsPort, AsrPort {
    private val resolvedBinary: Path? = binary
    private val commandRunner: CommandRunner = runner ?: ProcessCommandRunner(timeoutSeconds)

    override suspend fun synthesize(req: TtsRequest): TtsResult {
        val bin = resolvedBinary
            ?: throw IllegalStateException("audiocpp_cli binary not found on PATH or AUDIOCPP_CLI")
        val output = Files.createTempFile("audiocpp-tts-", ".wav")
        try {
            val command = mutableListOf(
                bin.toString(),
                "--task", "tts",
                "--family", family,
                "--model", modelPath.toString(),
                "--backend", backend,
            )
            deviceIndex?.let { command += listOf("--device", it.toString()) }
            threads?.let { command += listOf("--threads", it.toString()) }
            command += listOf(
                "--seed", AudioKeys.seed(req).toString(),
                "--text", req.text,
                "--voice-id", req.voice.voiceId,
                "--out", output.toString(),
            )
            val outcome = commandRunner.run(command)
            if (outcome.exitCode != 0) throw failure(outcome, "tts")
            val audio = Files.readAllBytes(output)
            val stats = WavAnalyzer().analyze(output)
            return TtsResult(
                provider = PROVIDER_ID,
                model = req.model ?: family,
                seed = AudioKeys.seed(req),
                sha256 = sha256Hex(audio),
                durationS = stats.durationS,
                metrics = mapOf(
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
        val bin = resolvedBinary
            ?: throw IllegalStateException("audiocpp_cli binary not found on PATH or AUDIOCPP_CLI")
        val input = Files.createTempFile("audiocpp-asr-", ".wav")
        val transcript = Files.createTempFile("audiocpp-asr-", ".txt")
        try {
            Files.write(input, req.audio)
            val command = mutableListOf(
                bin.toString(),
                "--task", "asr",
                "--family", family,
                "--model", modelPath.toString(),
                "--backend", backend,
            )
            deviceIndex?.let { command += listOf("--device", it.toString()) }
            threads?.let { command += listOf("--threads", it.toString()) }
            command += listOf(
                "--audio", input.toString(),
                "--language", req.language,
                "--text-out", transcript.toString(),
            )
            // the transcript file was just created empty by createTempFile;
            // a model that writes nothing must not inherit stale content
            Files.writeString(transcript, "")
            val outcome = commandRunner.run(command)
            if (outcome.exitCode != 0) throw failure(outcome, "asr")
            val fromFile = Files.readString(transcript).trim()
            val text = fromFile.ifEmpty { outcome.stdout.trim() }
            return AsrResult(text = text, language = req.language)
        } finally {
            Files.deleteIfExists(input)
            Files.deleteIfExists(transcript)
        }
    }

    private fun failure(outcome: CommandOutcome, operation: String): IllegalStateException {
        val detail = outcome.stderr.ifBlank { outcome.stdout }.trim()
        return IllegalStateException(
            "audiocpp_cli $operation failed (exit ${outcome.exitCode}): ${detail.take(200)}",
        )
    }

    private fun wordCount(text: String): Int =
        text.trim().split(WHITESPACE).filter { it.isNotEmpty() }.size

    private companion object {
        const val PROVIDER_ID = "audiocpp"
        val WHITESPACE = Regex("\\s+")

        fun locateDefaultBinary(): Path? = BinaryLocator.locate(
            "audiocpp_cli",
            configuredPath = System.getenv("AUDIOCPP_CLI")
                ?.takeIf { it.isNotBlank() }
                ?.let { Path.of(it) },
        )
    }
}
