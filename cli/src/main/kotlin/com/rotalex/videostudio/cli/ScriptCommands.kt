package com.rotalex.videostudio.cli

import com.github.ajalt.clikt.core.CliktCommand
import com.github.ajalt.clikt.core.ProgramResult
import com.github.ajalt.clikt.parameters.arguments.argument
import com.github.ajalt.clikt.parameters.options.flag
import com.github.ajalt.clikt.parameters.options.option
import com.github.ajalt.clikt.parameters.types.path
import com.rotalex.videostudio.core.engine.script.LegacyScriptReader
import com.rotalex.videostudio.core.engine.script.ScriptValidator
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

class ScriptCommand : CliktCommand(name = "script") {
    override fun run() = Unit
}

class ScriptValidateCommand : CliktCommand(name = "validate") {
    private val file by argument("file").path()
    private val gate by option("--gate").flag()
    private val json by option("--json").flag()

    override fun run() {
        val script = try {
            LegacyScriptReader().read(file)
        } catch (error: IllegalArgumentException) {
            echo(error.message)
            throw ProgramResult(5)
        }
        val validation = ScriptValidator().validate(script)

        if (json) {
            echo(Json { prettyPrint = true; encodeDefaults = true }.encodeToString(validation))
        } else {
            echo("script: $file")
            validation.checks.forEach { check ->
                echo("${if (check.ok) "PASS" else "FAIL"} ${check.id} — ${check.detail}")
            }
            val passed = validation.checks.count { it.ok }
            echo("${if (validation.ok) "valid" else "invalid"}: $passed/${validation.checks.size} checks passed")
        }

        if (gate && !validation.ok) {
            throw ProgramResult(1)
        }
    }
}
