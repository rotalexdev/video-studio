package com.rotalex.videostudio.cli

import com.github.ajalt.clikt.core.CliktCommand
import com.github.ajalt.clikt.core.ProgramResult
import com.github.ajalt.clikt.parameters.arguments.argument
import com.github.ajalt.clikt.parameters.options.flag
import com.github.ajalt.clikt.parameters.options.option
import com.rotalex.videostudio.core.domain.VoiceProfile
import com.rotalex.videostudio.core.engine.audio.MockProvider
import com.rotalex.videostudio.core.engine.audio.VoiceProfileLoader
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

class VoiceCommand : CliktCommand(name = "voice") {
    override fun run() = Unit
}

class VoiceListCommand : CliktCommand(name = "list") {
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
