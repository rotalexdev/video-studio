package com.rotalex.videostudio.cli

import com.github.ajalt.clikt.core.CliktCommand
import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.core.ProgramResult
import com.github.ajalt.clikt.parameters.arguments.argument
import com.github.ajalt.clikt.parameters.options.default
import com.github.ajalt.clikt.parameters.options.flag
import com.github.ajalt.clikt.parameters.options.option
import com.github.ajalt.clikt.parameters.types.int
import com.github.ajalt.clikt.parameters.types.path
import com.rotalex.videostudio.core.data.Workspace
import com.rotalex.videostudio.core.domain.VoiceProfile
import com.rotalex.videostudio.core.engine.audio.MockProvider
import com.rotalex.videostudio.core.engine.audio.VoiceProfileLoader
import com.rotalex.videostudio.core.engine.identity.IdentityChecker
import com.rotalex.videostudio.core.engine.manifest.ManifestIndex
import com.rotalex.videostudio.core.engine.script.BibleLintService
import com.rotalex.videostudio.core.engine.script.LegacyScriptReader
import com.rotalex.videostudio.core.engine.voiceprint.ProcessAsrProvider
import com.rotalex.videostudio.core.engine.voiceprint.ProcessVoiceSynthProvider
import com.rotalex.videostudio.core.engine.voiceprint.VoicePackageInput
import com.rotalex.videostudio.core.engine.voiceprint.VoiceScriptInput
import com.rotalex.videostudio.core.engine.voiceprint.VoiceprintAccount
import com.rotalex.videostudio.core.engine.voiceprint.VoiceprintChecker
import java.nio.file.Files
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

class VoiceCommand : CliktCommand(name = "voice") {
    override fun help(context: Context): String = "Voice profiles: list, show, test, check and probe."

    override fun run() = Unit
}

class VoiceListCommand : CliktCommand(name = "list") {
    override fun help(context: Context): String = "List voice profiles."

    private val json by option("--json").flag()

    override fun run() {
        val voices = VoiceProfileLoader().loadBundled()
        if (json) {
            echo(Json { prettyPrint = true; encodeDefaults = true }.encodeToString(voices))
            return
        }
        for (voice in voices) {
            echo("${voice.id} (${voice.label}) voice=${voice.voiceId} speed=${voice.speed} wpm=${voice.wpmEst}")
        }
    }
}

class VoiceShowCommand : CliktCommand(name = "show") {
    override fun help(context: Context): String = "Show one voice profile."

    private val id by argument("id")
    private val json by option("--json").flag()

    override fun run() {
        val voice = VoiceProfileLoader().loadBundled().firstOrNull { it.id == id } ?: run {
            echo("Unknown voice: $id")
            throw ProgramResult(5)
        }
        if (json) {
            echo(Json { prettyPrint = true; encodeDefaults = true }.encodeToString(voice))
            return
        }
        echo("id: ${voice.id}")
        echo("label: ${voice.label}")
        echo("provider: ${voice.provider ?: "-"}")
        echo("voice: ${voice.voiceId}")
        echo("speed: ${voice.speed}")
        echo("wpm: ${voice.wpmEst}")
        echo("language: ${voice.language}")
        echo("sampleRate: ${voice.sampleRate}")
    }
}

class VoiceTestCommand : CliktCommand(name = "test") {
    override fun help(context: Context): String = "Voice fingerprint test via TTS+ASR (T18)."

    private val id by argument("id")
    private val json by option("--json").flag()

    override fun run() {
        val result = runBlocking { MockProvider().test(id) }
        if (json) {
            echo(Json { prettyPrint = true; encodeDefaults = true }.encodeToString(result))
        } else {
            echo("${if (result.ok) "PASS" else "FAIL"} ${result.voiceId} — ${result.detail}")
        }
        if (!result.ok) {
            throw ProgramResult(5)
        }
    }
}

private fun voiceprintAccounts(
    payload: java.nio.file.Path,
    fail: (String) -> Nothing,
): List<VoiceprintAccount> {
    val legacy = try {
        IdentityChecker().readLegacyAccounts(payload)
    } catch (error: Exception) {
        fail("Could not read legacy cuentas.yml: ${error.message}")
    }
    if (legacy != null) {
        return legacy.map { VoiceprintAccount(id = it.id, voiceAlias = it.voiceId) }
    }
    return com.rotalex.videostudio.core.accounts.FileAccountStore(
        Workspace.detect().root,
    ).list().map { VoiceprintAccount(id = it.id, voiceAlias = it.voiceId) }
}

/**
 * `voice check` (T18) — fingerprint consistency over accounts,
 * packages and scripts: V1 alias exists, V2 fingerprint unique,
 * V3 package voice == account fingerprint, V4 planning drift.
 * `--gate` exits 1 on FAIL findings.
 */
class VoiceCheckCommand : CliktCommand(name = "check") {
    override fun help(context: Context): String = "Per-account voice fingerprint consistency V1-V4 (T18)."

    private val legacy by option("--legacy").path()
    private val gate by option("--gate").flag()
    private val json by option("--json").flag()

    override fun run() {
        val payload = legacy ?: Workspace.detect().root
        val checker = VoiceprintChecker(ProcessVoiceSynthProvider())
        val (voices, _) = checker.loadCatalog(payload)
        val accounts = voiceprintAccounts(payload) { message ->
            echo(message)
            throw ProgramResult(5)
        }

        val packages = ManifestIndex.scan(payload).map { entry ->
            VoicePackageInput(
                slug = entry.folder,
                account = entry.account,
                voiceId = entry.voiceId,
                zaiVoice = entry.voiceZai,
                speed = entry.voiceSpeed,
                wpmEst = entry.voiceWpm,
            )
        }

        val guionesDir = payload.resolve("fabrica-guiones").resolve("guiones")
        val scripts = if (Files.isDirectory(guionesDir)) {
            val reader = LegacyScriptReader()
            val files = Files.list(guionesDir).use { stream ->
                stream
                    .filter { Files.isRegularFile(it) }
                    .filter { it.fileName.toString().startsWith("guion") && it.fileName.toString().endsWith(".yaml") }
                    .sorted()
                    .toList()
            }
            files.mapNotNull { file ->
                val script = runCatching { reader.read(file) }.getOrNull() ?: return@mapNotNull null
                VoiceScriptInput(
                    slug = BibleLintService.slugOf(file.fileName.toString()),
                    account = script.account,
                    voiceWpm = script.voiceWpm,
                )
            }
        } else {
            emptyList()
        }

        val findings = checker.check(accounts, voices, packages, scripts)
        val fails = findings.count { it.severity == "FAIL" }

        if (json) {
            echo(Json { prettyPrint = true; encodeDefaults = true }.encodeToString(findings))
        } else {
            echo("VOICE-FINGERPRINT: $fails FAIL · ${findings.size - fails} warnings")
            for (finding in findings) {
                echo("  [${finding.severity}] ${finding.rule}: ${finding.detail}")
            }
            if (findings.isEmpty()) {
                echo("Fingerprints consistent: 0 findings.")
            }
        }

        if (gate && fails > 0) {
            throw ProgramResult(1)
        }
    }
}

/**
 * `voice probe` (T18) — live fingerprint probe: synthesizes the
 * reference phrase per account through the TTS CLI, retries once
 * when out of band, stops on rate limiting (exit 3). `--asr` adds
 * the informative transcription round-trip.
 */
class VoiceProbeCommand : CliktCommand(name = "probe") {
    override fun help(context: Context): String = "Live fingerprint probe: duration band and ASR round-trip (T18)."

    private val legacy by option("--legacy").path()
    private val asr by option("--asr").flag()
    private val delay by option("--delay").int().default(8000)
    private val json by option("--json").flag()

    override fun run() {
        val payload = legacy ?: Workspace.detect().root
        val checker = VoiceprintChecker(
            synthProvider = ProcessVoiceSynthProvider(),
            asrProvider = if (asr) ProcessAsrProvider() else null,
        )
        val (voices, reference) = checker.loadCatalog(payload)
        val accounts = voiceprintAccounts(payload) { message ->
            echo(message)
            throw ProgramResult(5)
        }
        val tmpDir = payload.resolve("tmp").resolve("voz_huella")

        echo("PROBE live fingerprint (reference phrase from voces.yml):")
        val (rows, rateLimited) = checker.probe(
            accounts = accounts,
            voices = voices,
            referencePhrase = reference,
            tmpDir = tmpDir,
            delayMs = delay.toLong(),
            withAsr = asr,
        )
        for (row in rows) {
            val stateText = row.state.ifEmpty { row.detail }
            val asrText = row.asrOverlap?.let { overlap -> " · asr $overlap" } ?: ""
            echo(
                "  ${row.account.padEnd(16)} ${row.voiceId.padEnd(10)} @${row.speed} " +
                    "-> ${row.durationS ?: "-"}s (calibrated ${row.calibratedS}s) $stateText$asrText",
            )
        }
        val inBand = rows.count { it.state == "IN_BAND" }
        if (json) {
            echo(Json { prettyPrint = true; encodeDefaults = true }.encodeToString(rows))
        } else {
            echo("PROBE: $inBand/${rows.size} in band")
        }
        if (rateLimited) throw ProgramResult(3)
        if (rows.any { it.state != "IN_BAND" }) throw ProgramResult(1)
    }
}
