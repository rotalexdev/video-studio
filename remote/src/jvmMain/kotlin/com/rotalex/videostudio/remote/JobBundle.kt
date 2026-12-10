package com.rotalex.videostudio.remote

import java.io.ByteArrayOutputStream
import java.io.OutputStream
import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Builds the deterministic job bundle uploaded to Colab:
 * `job.json`, `run.sh`, `bootstrap.sh` and every input file
 * (workspace-relative paths preserved). Entries are sorted with
 * zeroed timestamps, so identical inputs yield identical bytes
 * (and therefore the same idempotency sha256).
 */
object BundleBuilder {
    private val json = Json { prettyPrint = true; encodeDefaults = true }

    fun build(spec: JobSpec, inputsRoot: Path, out: OutputStream): String {
        val root = inputsRoot.toAbsolutePath().normalize()
        val entries = linkedMapOf<String, ByteArray>()
        entries["job.json"] = json.encodeToString(spec).toByteArray()
        entries["run.sh"] = runScript(spec).toByteArray()
        entries["bootstrap.sh"] = bootstrapScript().toByteArray()
        for (input in spec.inputs) {
            val rel = Path.of(input)
            require(!rel.isAbsolute) { "input must be workspace-relative: $input" }
            val target = root.resolve(rel).normalize()
            require(target.startsWith(root)) { "input escapes the workspace: $input" }
            require(Files.isRegularFile(target)) { "input not found: $input" }
            entries[input] = Files.readAllBytes(target)
        }
        val bytes = zip(entries)
        out.write(bytes)
        return sha256Hex(bytes)
    }

    private fun runScript(spec: JobSpec): String = buildString {
        appendLine("#!/usr/bin/env bash")
        appendLine("set -euo pipefail")
        for ((key, value) in spec.env.toSortedMap()) {
            appendLine("export " + key + "=" + shellQuote(value))
        }
        appendLine(spec.command.joinToString(" ") { shellQuote(it) })
    }

    private fun bootstrapScript(): String = buildString {
        appendLine("#!/usr/bin/env bash")
        appendLine("set -euo pipefail")
        appendLine("cd \"$(dirname \"$0\")\"")
        appendLine("unzip -qo bundle.zip -d job")
        appendLine("cd job")
        appendLine("bash run.sh")
    }

    private fun shellQuote(value: String): String =
        "'" + value.replace("'", "'\\''") + "'"

    private fun zip(entries: Map<String, ByteArray>): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            for ((name, bytes) in entries.toSortedMap()) {
                val entry = ZipEntry(name)
                entry.time = 0L
                entry.method = ZipEntry.DEFLATED
                zip.putNextEntry(entry)
                zip.write(bytes)
                zip.closeEntry()
            }
        }
        return out.toByteArray()
    }
}

internal fun sha256Hex(bytes: ByteArray): String =
    MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
