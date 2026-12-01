package com.rotalex.videostudio.cli

import com.github.ajalt.clikt.core.CliktCommand
import com.github.ajalt.clikt.core.ProgramResult
import com.github.ajalt.clikt.parameters.arguments.argument
import com.rotalex.videostudio.core.data.ConfigStore
import com.rotalex.videostudio.core.data.Workspace

class ConfigCommand : CliktCommand(name = "config") {
    override fun run() = Unit
}

class ConfigListCommand : CliktCommand(name = "list") {
    override fun run() {
        val config = ConfigStore(Workspace.detect().configFile).list()
        if (config.isEmpty()) {
            echo("No configuration values.")
            return
        }
        config.toSortedMap().forEach { (key, value) -> echo("$key=$value") }
    }
}

class ConfigGetCommand : CliktCommand(name = "get") {
    private val key by argument("key")

    override fun run() {
        val value = ConfigStore(Workspace.detect().configFile).get(key)
        if (value == null) {
            echo("Configuration key not found: $key")
            throw ProgramResult(5)
        }
        echo(value)
    }
}

class ConfigSetCommand : CliktCommand(name = "set") {
    private val key by argument("key")
    private val value by argument("value")

    override fun run() {
        ConfigStore(Workspace.detect().configFile).set(key, value)
        echo("$key=$value")
    }
}

class ConfigRemoveCommand : CliktCommand(name = "remove") {
    private val key by argument("key")

    override fun run() {
        val store = ConfigStore(Workspace.detect().configFile)
        if (store.get(key) == null) {
            echo("Configuration key not found: $key")
            throw ProgramResult(5)
        }
        store.remove(key)
        echo("removed: $key")
    }
}
