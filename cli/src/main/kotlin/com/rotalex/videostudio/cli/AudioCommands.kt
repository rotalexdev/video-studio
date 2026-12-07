package com.rotalex.videostudio.cli

import com.github.ajalt.clikt.core.CliktCommand
import com.github.ajalt.clikt.core.ProgramResult
import com.github.ajalt.clikt.parameters.arguments.argument
import com.github.ajalt.clikt.parameters.options.flag
import com.github.ajalt.clikt.parameters.options.option
import com.github.ajalt.clikt.parameters.options.required
import com.github.ajalt.clikt.parameters.types.double
import com.github.ajalt.clikt.parameters.types.int
import com.github.ajalt.clikt.parameters.types.path
import com.rotalex.videostudio.core.data.Workspace
import com.rotalex.videostudio.core.domain.HardwareProfile
import com.rotalex.videostudio.core.domain.TtsRequest
import com.rotalex.videostudio.core.engine.audio.AudioCache
import com.rotalex.videostudio.core.engine.audio.AudioCatalogLoader
import com.rotalex.videostudio.core.engine.audio.AudioCppCliProvider
import com.rotalex.videostudio.core.engine.audio.AudioCppServerProvider
import com.rotalex.videostudio.core.engine.audio.AudioTtsService
import com.rotalex.videostudio.core.engine.audio.BinaryLocator
import com.rotalex.videostudio.core.engine.audio.OpenAiCompatibleProvider
import com.rotalex.videostudio.core.engine.audio.HardwareProbe
import com.rotalex.videostudio.core.domain.ModelInstallSpec
import com.rotalex.videostudio.core.engine.audio.MockProvider
import com.rotalex.videostudio.core.engine.audio.ModelInstaller
import com.rotalex.videostudio.core.engine.audio.TtsPort
import com.rotalex.videostudio.core.engine.audio.VoiceProfileLoader
import com.rotalex.videostudio.core.engine.audio.ZaiCliProvider
import java.nio.file.Files
import java.nio.file.Path
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

class AudioCommand : CliktCommand(name = "audio") {
    override fun run() = Unit
}

class AudioModelsCommand : CliktCommand(name = "models") {
    private val catalog by option("--catalog").path()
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
    private val voice by option("--voice").required()
    private val text by option("--text").required()
    private val out by option("--out").path().required()
    private val provider by option("--provider")
    private val baseUrl by option("--base-url")
    private val model by option("--model")
    private val apiKeyEnv by option("--api-key-env")
    private val family by option("--family")
    private val modelPath by option("--model-path").path()
    private val backend by option("--backend")
    private val threads by option("--threads").int()
    private val seed by option("--seed").int()
    private val speed by option("--speed").double()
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
        val ttsProvider: TtsPort = when (providerName) {
            "mock" -> MockProvider(voices)
            "zai" -> {
                val binary = BinaryLocator.locate(
                    "z-ai",
                    configuredPath = System.getenv("ZAI_BIN")
                        ?.takeIf { it.isNotBlank() }
                        ?.let { Path.of(it) },
                )
                if (binary == null) {
                    echo("z-ai binary not found on PATH or ZAI_BIN")
                    throw ProgramResult(5)
                }
                ZaiCliProvider(binary = binary)
            }
            "audiocpp" -> {
                val familyValue = family
                val modelPathValue = modelPath
                if (familyValue == null || modelPathValue == null) {
                    echo("--family and --model-path are required for audiocpp")
                    throw ProgramResult(5)
                }
                val binary = BinaryLocator.locate(
                    "audiocpp_cli",
                    configuredPath = System.getenv("AUDIOCPP_CLI")
                        ?.takeIf { it.isNotBlank() }
                        ?.let { Path.of(it) },
                )
                if (binary == null) {
                    echo("audiocpp_cli binary not found on PATH or AUDIOCPP_CLI")
                    throw ProgramResult(5)
                }
                AudioCppCliProvider(
                    family = familyValue,
                    modelPath = modelPathValue,
                    binary = binary,
                    backend = backend ?: "cpu",
                    threads = threads,
                )
            }
            "audiocpp-server" -> {
                val modelId = model
                if (modelId == null) {
                    echo("--model is required for audiocpp-server")
                    throw ProgramResult(5)
                }
                AudioCppServerProvider(
                    baseUrl = baseUrl ?: "http://127.0.0.1:8080",
                    modelId = modelId,
                )
            }
            "openai" -> {
                val resolvedBaseUrl = baseUrl
                    ?: System.getenv("OPENAI_BASE_URL")
                    ?: "https://api.openai.com/v1"
                val keyEnv = apiKeyEnv ?: "OPENAI_API_KEY"
                OpenAiCompatibleProvider(
                    baseUrl = resolvedBaseUrl,
                    apiKey = System.getenv(keyEnv),
                    defaultModel = model,
                )
            }
            else -> {
                echo("Unknown provider: $providerName (expected mock, zai, audiocpp, audiocpp-server, or openai)")
                throw ProgramResult(5)
            }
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
    private val catalog by option("--catalog").path()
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
    private val packageId by argument("package")
    private val modelsRoot by option("--models-root").path().required()
    private val specPath by option("--spec").path()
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
