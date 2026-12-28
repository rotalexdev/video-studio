package com.rotalex.videostudio.cli

import com.github.ajalt.clikt.core.CliktCommand
import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.core.ProgramResult
import com.github.ajalt.clikt.parameters.arguments.argument
import com.github.ajalt.clikt.parameters.options.flag
import com.github.ajalt.clikt.parameters.options.help
import com.github.ajalt.clikt.parameters.options.option
import com.github.ajalt.clikt.parameters.options.required
import com.github.ajalt.clikt.parameters.types.double
import com.github.ajalt.clikt.parameters.types.int
import com.github.ajalt.clikt.parameters.types.long
import com.github.ajalt.clikt.parameters.types.path
import com.rotalex.videostudio.core.data.Workspace
import com.rotalex.videostudio.core.domain.HardwareProfile
import com.rotalex.videostudio.core.domain.TtsRequest
import com.rotalex.videostudio.core.engine.audio.AudioBench
import com.rotalex.videostudio.core.engine.audio.AudioCache
import com.rotalex.videostudio.core.engine.audio.AudioCatalogLoader
import com.rotalex.videostudio.core.engine.audio.AudioTtsService
import com.rotalex.videostudio.core.engine.audio.AudioProviderConfig
import com.rotalex.videostudio.core.engine.audio.AudioProviderFactory
import com.rotalex.videostudio.core.domain.AlignRequest
import com.rotalex.videostudio.core.domain.AsrRequest
import com.rotalex.videostudio.core.engine.audio.BinaryLocator
import com.rotalex.videostudio.core.engine.audio.HardwareProbe
import com.rotalex.videostudio.core.domain.ModelInstallSpec
import com.rotalex.videostudio.core.engine.audio.MockProvider
import com.rotalex.videostudio.core.engine.audio.ModelInstaller
import com.rotalex.videostudio.core.engine.audio.VoiceProfileLoader
import com.rotalex.videostudio.core.engine.audio.WavAnalyzer
import com.rotalex.videostudio.core.engine.audio.procedural.ProceduralException
import com.rotalex.videostudio.core.engine.audio.procedural.ProceduralSynth
import java.nio.file.Files
import java.nio.file.Path
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

class AudioCommand : CliktCommand(name = "audio") {
    override fun help(context: Context): String = "Audio catalog, TTS, ASR, alignment, benchmark and diagnostics."

    override fun run() = Unit
}

class AudioModelsCommand : CliktCommand(name = "models") {
    override fun help(context: Context): String = "List the curated audio model catalog."

    private val catalog by option("--catalog").path().help("Path to the audio model catalog file.")
    private val json by option("--json").flag()

    override fun run() {
        val loader = AudioCatalogLoader()
        val loaded = try {
            if (catalog != null) loader.load(catalog!!) else loader.loadBundled()
        } catch (error: IllegalArgumentException) {
            echo(error.message)
            throw ProgramResult(5)
        }

        if (json) {
            echo(Json { prettyPrint = true; encodeDefaults = true }.encodeToString(loaded))
            return
        }

        for (role in loaded.roles) {
            val constraints = role.constraints?.let { constraints ->
                val language = constraints.language?.let { "language=$it" }
                val commercial = constraints.commercial?.let { "commercial=$it" }
                listOfNotNull(language, commercial).joinToString(", ")
            }
            val suffix = if (constraints.isNullOrEmpty()) "" else " ($constraints)"
            echo("${role.role}: default=${role.defaultCandidate} candidates=${role.candidates.joinToString(", ")}$suffix")
        }
        for (provider in loaded.providers) {
            val target = provider.binary ?: provider.baseUrl ?: provider.model ?: ""
            val targetSuffix = if (target.isEmpty()) "" else " $target"
            echo("${provider.id} (${provider.kind})$targetSuffix priority=${provider.priority}")
        }
    }
}

@Serializable
private data class AudioTtsOutput(
    val provider: String,
    val model: String,
    val seed: Int,
    val sha256: String,
    val durationS: Double,
    val out: String,
    val cacheHit: Boolean,
)

class AudioTtsCommand : CliktCommand(name = "tts") {
    override fun help(context: Context): String = "Synthesize speech through a configured provider."

    private val voice by option("--voice").required().help("Voice profile name.")
    private val text by option("--text").required()
    private val out by option("--out").path().required()
    private val provider by option("--provider").help("Audio provider name.")
    private val baseUrl by option("--base-url").help("Audio provider base URL.")
    private val model by option("--model").help("Audio model name.")
    private val apiKeyEnv by option("--api-key-env").help("Name of the env var holding the provider API key.")
    private val family by option("--family").help("Audio model family name.")
    private val modelPath by option("--model-path").path().help("Path to the audio model file.")
    private val backend by option("--backend").help("Audio backend name.")
    private val threads by option("--threads").int()
    private val seed by option("--seed").int().help("Random seed for synthesis.")
    private val speed by option("--speed").double().help("Speech speed multiplier.")
    private val cacheDir by option("--cache-dir").path()
    private val noCache by option("--no-cache").flag()
    private val json by option("--json").flag()

    override fun run() {
        val voices = VoiceProfileLoader().loadBundled()
        val profile = voices.firstOrNull { it.id == voice } ?: run {
            echo("Unknown voice: $voice")
            throw ProgramResult(5)
        }
        val providerName = provider ?: "mock"
        val providerConfig = AudioProviderConfig(
            family = family,
            modelPath = modelPath,
            backend = backend ?: "cpu",
            threads = threads,
            baseUrl = baseUrl,
            model = model,
            apiKey = System.getenv(apiKeyEnv ?: "OPENAI_API_KEY"),
        )
        val ttsProvider = try {
            AudioProviderFactory(voices).createTts(providerName, providerConfig)
        } catch (error: IllegalArgumentException) {
            echo(error.message)
            throw ProgramResult(5)
        }
        val request = TtsRequest(
            text = text,
            voice = profile,
            provider = providerName,
            model = if (providerName == "audiocpp") modelPath?.toString() else model,
            speed = speed,
            seed = seed,
        )
        val cacheRoot = cacheDir ?: Workspace.detect().root.resolve("cache").resolve("audio")
        val service = AudioTtsService(ttsProvider, AudioCache(cacheRoot))
        val outcome = runBlocking { service.synthesize(request, useCache = !noCache) }

        out.parent?.let { Files.createDirectories(it) }
        Files.write(out, outcome.result.audio)

        val output = AudioTtsOutput(
            provider = outcome.result.provider,
            model = outcome.result.model,
            seed = outcome.result.seed,
            sha256 = outcome.result.sha256,
            durationS = outcome.result.durationS,
            out = out.toString(),
            cacheHit = outcome.cacheHit,
        )
        if (json) {
            echo(Json { prettyPrint = true; encodeDefaults = true }.encodeToString(output))
        } else {
            val cacheLabel = if (outcome.cacheHit) "hit" else "miss"
            echo("wrote: $out (sha256 ${output.sha256} · ${output.durationS}s · cache $cacheLabel)")
        }
    }
}

@Serializable
private data class AudioProviderStatus(
    val id: String,
    val kind: String,
    val available: Boolean,
    val detail: String,
)

@Serializable
private data class AudioDoctorOutput(
    val hardware: HardwareProfile,
    val providers: List<AudioProviderStatus>,
)

class AudioDoctorCommand : CliktCommand(name = "doctor") {
    override fun help(context: Context): String = "Audio subsystem diagnostics."

    private val catalog by option("--catalog").path().help("Path to the audio model catalog file.")
    private val json by option("--json").flag()

    override fun run() {
        val loader = AudioCatalogLoader()
        val loaded = try {
            if (catalog != null) loader.load(catalog!!) else loader.loadBundled()
        } catch (error: IllegalArgumentException) {
            echo(error.message)
            throw ProgramResult(5)
        }
        val hardware = HardwareProbe().probe()
        val statuses = loaded.providers.map { provider ->
            when (provider.kind) {
                "audiocpp-cli", "zai-cli" -> {
                    val binary = provider.binary ?: provider.id
                    val located = BinaryLocator.locate(binary)
                    AudioProviderStatus(
                        id = provider.id,
                        kind = provider.kind,
                        available = located != null,
                        detail = located?.toString() ?: "binary not found: $binary",
                    )
                }
                else -> {
                    val endpoint = provider.baseUrl ?: provider.binary ?: "not configured"
                    val tokenState = provider.tokenEnv?.let { env ->
                        if (System.getenv(env) != null) "token env $env set" else "token env $env unset"
                    } ?: "no token env configured"
                    AudioProviderStatus(
                        id = provider.id,
                        kind = provider.kind,
                        available = provider.baseUrl != null,
                        detail = "$endpoint · $tokenState",
                    )
                }
            }
        }
        val output = AudioDoctorOutput(hardware = hardware, providers = statuses)

        if (json) {
            echo(Json { prettyPrint = true; encodeDefaults = true }.encodeToString(output))
            return
        }

        echo("hardware: ${hardware.os}/${hardware.arch} · ${hardware.cpuCores} cores · ${hardware.ramGb} GB RAM")
        if (hardware.devices.isEmpty()) {
            echo("- devices: none detected")
        } else {
            for (device in hardware.devices) {
                echo("- device: ${device.name} (${device.kind})")
            }
        }
        for (status in statuses) {
            val mark = if (status.available) "available" else "not available"
            echo("- ${status.id} (${status.kind}): $mark — ${status.detail}")
        }
    }
}

class AudioInstallCommand : CliktCommand(name = "install") {
    override fun help(context: Context): String = "Install audio.cpp models."

    private val packageId by argument("package")
    private val modelsRoot by option("--models-root").path().required().help("Models root directory.")
    private val specPath by option("--spec").path().help("Path to a model install spec JSON file.")
    private val json by option("--json").flag()

    override fun run() {
        val spec = specPath?.let { path ->
            try {
                Json.decodeFromString<ModelInstallSpec>(Files.readString(path))
            } catch (error: Exception) {
                echo("Invalid spec file: ${error.message}")
                throw ProgramResult(5)
            }
        }
        val binary = BinaryLocator.locate(
            "audiocpp_model_manager",
            configuredPath = System.getenv("AUDIOCPP_MODEL_MANAGER")
                ?.takeIf { it.isNotBlank() }
                ?.let { Path.of(it) },
        )
        if (binary == null) {
            echo("audiocpp_model_manager binary not found on PATH or AUDIOCPP_MODEL_MANAGER")
            throw ProgramResult(5)
        }
        val outcome = try {
            ModelInstaller(binary = binary).install(packageId, modelsRoot, spec)
        } catch (error: IllegalStateException) {
            echo(error.message)
            throw ProgramResult(1)
        }

        if (json) {
            echo(Json { prettyPrint = true; encodeDefaults = true }.encodeToString(outcome))
        } else {
            echo(
                "installed: ${outcome.packageId} -> ${outcome.modelsRoot} " +
                    "(${outcome.verifiedFiles} files verified, ${outcome.files.size} files)",
            )
        }
    }
}

class AudioAsrCommand : CliktCommand(name = "asr") {
    override fun help(context: Context): String = "Transcribe audio (ASR)."

    private val input by argument("input").path()
    private val provider by option("--provider").required().help("Audio provider name.")
    private val family by option("--family").help("Audio model family name.")
    private val modelPath by option("--model-path").path().help("Path to the audio model file.")
    private val backend by option("--backend").help("Audio backend name.")
    private val threads by option("--threads").int()
    private val baseUrl by option("--base-url").help("Audio provider base URL.")
    private val model by option("--model").help("Audio model name.")
    private val apiKeyEnv by option("--api-key-env").help("Name of the env var holding the provider API key.")
    private val language by option("--language")
    private val json by option("--json").flag()

    override fun run() {
        if (!Files.isRegularFile(input)) {
            echo("Input file not found: $input")
            throw ProgramResult(5)
        }
        val config = AudioProviderConfig(
            family = family,
            modelPath = modelPath,
            backend = backend ?: "cpu",
            threads = threads,
            baseUrl = baseUrl,
            model = model,
            apiKey = System.getenv(apiKeyEnv ?: "OPENAI_API_KEY"),
        )
        val asrProvider = try {
            AudioProviderFactory().createAsr(provider, config)
        } catch (error: IllegalArgumentException) {
            echo(error.message)
            throw ProgramResult(5)
        }
        val result = try {
            runBlocking {
                asrProvider.transcribe(
                    AsrRequest(
                        audio = Files.readAllBytes(input),
                        language = language ?: "es",
                        model = model,
                    ),
                )
            }
        } catch (error: IllegalStateException) {
            echo(error.message)
            throw ProgramResult(1)
        }

        if (json) {
            echo(Json { prettyPrint = true; encodeDefaults = true }.encodeToString(result))
        } else {
            echo(result.text)
        }
    }
}

class AudioBenchCommand : CliktCommand(name = "bench") {
    override fun help(context: Context): String = "Benchmark audio providers locally."

    private val provider by option("--provider").help("Audio provider name.")
    private val voice by option("--voice").required().help("Voice profile name.")
    private val text by option("--text").required()
    private val runsOption by option("--runs").int()
    private val family by option("--family").help("Audio model family name.")
    private val modelPath by option("--model-path").path().help("Path to the audio model file.")
    private val backend by option("--backend").help("Audio backend name.")
    private val threads by option("--threads").int()
    private val baseUrl by option("--base-url").help("Audio provider base URL.")
    private val model by option("--model").help("Audio model name.")
    private val apiKeyEnv by option("--api-key-env").help("Name of the env var holding the provider API key.")
    private val seed by option("--seed").int().help("Random seed for synthesis.")
    private val speed by option("--speed").double().help("Speech speed multiplier.")
    private val json by option("--json").flag()

    override fun run() {
        val voices = VoiceProfileLoader().loadBundled()
        val profile = voices.firstOrNull { it.id == voice } ?: run {
            echo("Unknown voice: $voice")
            throw ProgramResult(5)
        }
        val providerName = provider ?: "mock"
        val config = AudioProviderConfig(
            family = family,
            modelPath = modelPath,
            backend = backend ?: "cpu",
            threads = threads,
            baseUrl = baseUrl,
            model = model,
            apiKey = System.getenv(apiKeyEnv ?: "OPENAI_API_KEY"),
        )
        val ttsProvider = try {
            AudioProviderFactory(voices).createTts(providerName, config)
        } catch (error: IllegalArgumentException) {
            echo(error.message)
            throw ProgramResult(5)
        }
        val request = TtsRequest(
            text = text,
            voice = profile,
            provider = providerName,
            model = if (providerName == "audiocpp") modelPath?.toString() else model,
            speed = speed,
            seed = seed,
        )
        val report = try {
            runBlocking { AudioBench().bench(ttsProvider, request, runs = runsOption ?: 3) }
        } catch (error: IllegalArgumentException) {
            echo(error.message)
            throw ProgramResult(5)
        } catch (error: IllegalStateException) {
            echo(error.message)
            throw ProgramResult(1)
        }

        if (json) {
            echo(Json { prettyPrint = true; encodeDefaults = true }.encodeToString(report))
        } else {
            for (run in report.runs) {
                echo(
                    "run ${run.run}: ${run.durationS}s · ${run.wallMs}ms · " +
                        "RTF ${String.format(java.util.Locale.ROOT, "%.2f", run.rtf)}",
                )
            }
            echo(
                "median: RTF ${String.format(java.util.Locale.ROOT, "%.2f", report.medianRtf)} · " +
                    "${report.medianDurationS}s (provider ${report.provider})",
            )
        }
    }
}

class AudioAlignCommand : CliktCommand(name = "align") {
    override fun help(context: Context): String = "Word-level alignment with forced alignment."

    private val input by argument("input").path()
    private val provider by option("--provider").required().help("Audio provider name.")
    private val text by option("--text").required()
    private val model by option("--model").help("Audio model name.")
    private val baseUrl by option("--base-url").help("Audio provider base URL.")
    private val language by option("--language")
    private val json by option("--json").flag()

    override fun run() {
        if (!Files.isRegularFile(input)) {
            echo("Input file not found: $input")
            throw ProgramResult(5)
        }
        val config = AudioProviderConfig(baseUrl = baseUrl, model = model)
        val alignProvider = try {
            AudioProviderFactory().createAlign(provider, config)
        } catch (error: IllegalArgumentException) {
            echo(error.message)
            throw ProgramResult(5)
        }
        val result = try {
            runBlocking {
                alignProvider.align(
                    AlignRequest(
                        text = text,
                        audio = Files.readAllBytes(input),
                        language = language ?: "es",
                    ),
                )
            }
        } catch (error: IllegalStateException) {
            echo(error.message)
            throw ProgramResult(1)
        }

        if (json) {
            echo(Json { prettyPrint = true; encodeDefaults = true }.encodeToString(result))
        } else {
            for (segment in result.segments) {
                val start = String.format(java.util.Locale.ROOT, "%.3f", segment.startS)
                val end = String.format(java.util.Locale.ROOT, "%.3f", segment.endS)
                echo("$start-$end ${segment.text}")
            }
        }
    }
}

@Serializable
private data class ProceduralReport(
    val seed: Long,
    val preset: String,
    val frames: Int,
    val peakDbfs: Double,
    val rmsDbfs: Double,
    val sha256: String,
    val out: String,
)

class AudioProceduralCommand : CliktCommand(name = "procedural") {
    override fun help(context: Context): String = "Synthesize a deterministic seeded procedural WAV bed (offline)."

    private val preset by option("--preset")
        .required()
        .help("Preset name: pulse, arp, pad, sfx-sweep, sfx-blip, sfx-noise.")
    private val seed by option("--seed").long().help("Random seed for synthesis (default 7).")
    private val tempo by option("--tempo").double().help("Tempo in BPM (preset default when omitted).")
    private val duration by option("--duration")
        .double()
        .help("Duration in seconds (preset default when omitted, max 300).")
    private val out by option("--out").path().required().help("Output WAV path.")
    private val force by option("--force").flag().help("Overwrite the output file if it exists.")
    private val json by option("--json").flag()

    override fun run() {
        if (Files.exists(out) && !force) {
            echo("Output file already exists: $out (use --force to overwrite)")
            throw ProgramResult(EXIT_USER_ERROR)
        }
        val result =
            try {
                ProceduralSynth.render(
                    presetName = preset,
                    seed = seed ?: ProceduralSynth.DEFAULT_SEED,
                    tempoBpm = tempo,
                    durationS = duration,
                )
            } catch (error: ProceduralException) {
                echo(error.message)
                throw ProgramResult(EXIT_USER_ERROR)
            }
        Files.write(out, result.wavBytes)
        if (json) {
            val stats = WavAnalyzer().analyzeBytes(result.wavBytes)
            val reportJson =
                Json {
                    prettyPrint = true
                    encodeDefaults = true
                }
            echo(
                reportJson.encodeToString(
                    ProceduralReport(
                        seed = result.seed,
                        preset = result.preset,
                        frames = result.frames,
                        peakDbfs = stats.peakDbfs,
                        rmsDbfs = stats.rmsDbfs,
                        sha256 = result.sha256,
                        out = out.toString(),
                    ),
                ),
            )
        } else {
            echo(
                "wrote $out: preset=${result.preset} seed=${result.seed} " +
                    "frames=${result.frames} sha256=${result.sha256}",
            )
        }
    }

    private companion object {
        const val EXIT_USER_ERROR: Int = 5
    }
}
