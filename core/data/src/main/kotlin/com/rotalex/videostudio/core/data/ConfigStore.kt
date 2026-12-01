package com.rotalex.videostudio.core.data

import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.nio.file.Files
import java.nio.file.Path

/**
 * Small JSON-backed key/value configuration.
 *
 * The store is intentionally flat. Account-specific data belongs in the account
 * directory, not here.
 */
class ConfigStore(private val file: Path) {
    private val json = Json {
        prettyPrint = true
        encodeDefaults = true
    }

    fun list(): Map<String, String> {
        if (!Files.isRegularFile(file)) return emptyMap()
        return runCatching {
            json.decodeFromString<Map<String, String>>(Files.readString(file))
        }.getOrDefault(emptyMap())
    }

    fun get(key: String): String? = list()[key]

    fun set(key: String, value: String) {
        val next = list().toMutableMap()
        next[key] = value
        file.parent?.let { Files.createDirectories(it) }
        Files.writeString(file, json.encodeToString(next))
    }

    fun remove(key: String) {
        val next = list().toMutableMap()
        if (next.remove(key) != null) {
            file.parent?.let { Files.createDirectories(it) }
            Files.writeString(file, json.encodeToString(next))
        }
    }
}
