package com.rotalex.videostudio.cli

import com.github.ajalt.clikt.core.CliktCommand
import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.core.ProgramResult
import com.github.ajalt.clikt.parameters.arguments.argument
import com.rotalex.videostudio.core.data.ConfigStore
import com.rotalex.videostudio.core.data.Workspace

class ConfigCommand : CliktCommand(name = "config") {
    override fun help(context: Context): String = "Read and modify workspace configuration values."

    override fun run() = Unit
}

class ConfigListCommand(
    private val store: () -> ConfigStore = { ConfigStore(Workspace.detect().configFile) },
) : CliktCommand(name = "list") {
    override fun help(context: Context): String = "List configuration values."

    override fun run() {
        val config = store().list()
        if (config.isEmpty()) {
            echo("No configuration values.")
            return
        }
        config.toSortedMap().forEach { (key, value) -> echo("$key=$value") }
    }
}

class ConfigGetCommand(
    private val store: () -> ConfigStore = { ConfigStore(Workspace.detect().configFile) },
) : CliktCommand(name = "get") {
    override fun help(context: Context): String = "Read one configuration value."

    private val key by argument("key")

    override fun run() {
        val value = store().get(key)
        if (value == null) {
            echo("Configuration key not found: $key")
            throw ProgramResult(5)
        }
        echo(value)
    }
}

class ConfigSetCommand(
    private val store: () -> ConfigStore = { ConfigStore(Workspace.detect().configFile) },
) : CliktCommand(name = "set") {
    override fun help(context: Context): String = "Write one configuration value."

    private val key by argument("key")
    private val value by argument("value")

    override fun run() {
        store().set(key, value)
        echo("$key=$value")
    }
}

class ConfigRemoveCommand(
    private val store: () -> ConfigStore = { ConfigStore(Workspace.detect().configFile) },
) : CliktCommand(name = "remove") {
    override fun help(context: Context): String = "Remove one configuration value."

    private val key by argument("key")

    override fun run() {
        val configStore = store()
        if (configStore.get(key) == null) {
            echo("Configuration key not found: $key")
            throw ProgramResult(5)
        }
        configStore.remove(key)
        echo("removed: $key")
    }
}
