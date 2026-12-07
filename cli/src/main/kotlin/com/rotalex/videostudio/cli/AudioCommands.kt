package com.rotalex.videostudio.cli

import com.github.ajalt.clikt.core.CliktCommand
import com.github.ajalt.clikt.core.ProgramResult
import com.github.ajalt.clikt.parameters.options.flag
import com.github.ajalt.clikt.parameters.options.option
import com.github.ajalt.clikt.parameters.types.path
import com.rotalex.videostudio.core.engine.audio.AudioCatalogLoader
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
