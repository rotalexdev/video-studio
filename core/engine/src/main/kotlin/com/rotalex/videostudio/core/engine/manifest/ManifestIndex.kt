package com.rotalex.videostudio.core.engine.manifest

import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull

/**
 * One current package manifest under `fabrica-guiones/salidas/<folder>/`.
 */
data class ManifestEntry(
    val folder: String,
    val sha256: String,
    val scriptFile: String,
    val account: String,
    val wpmEst: Double? = null,
    val durationS: Double? = null,
    val voiceId: String? = null,
    val posters: List<String> = emptyList(),
    val voiceZai: String? = null,
    val voiceSpeed: Double? = null,
    val voiceWpm: Double? = null,
)

/**
 * Shared tolerant scan of the package manifests of a payload.
 *
 * Entries keep the sorted folder order and skip malformed manifests and
 * manifests missing the script identity fields — the same degradation
 * every legacy consumer applies. Tools that verify script freshness
 * compare [sha256Hex] of the script file against [ManifestEntry.sha256].
 */
object ManifestIndex {
    fun scan(payloadRoot: Path): List<ManifestEntry> {
        val salidas = payloadRoot.resolve("fabrica-guiones").resolve("salidas")
        if (!Files.isDirectory(salidas)) return emptyList()
        val manifestFiles = Files.list(salidas).use { stream ->
            stream
                .filter { Files.isDirectory(it) }
                .sorted()
                .toList()
                .mapNotNull { dir ->
                    val file = dir.resolve("manifest.json")
                    if (Files.isRegularFile(file)) dir.fileName.toString() to file else null
                }
        }
        return manifestFiles.mapNotNull { (folder, file) -> parse(folder, file) }
    }

    private fun parse(folder: String, file: Path): ManifestEntry? {
        val root = runCatching {
            Json.parseToJsonElement(Files.readString(file)) as? JsonObject
        }.getOrNull() ?: return null
        val guion = root["guion"] as? JsonObject ?: return null
        val sha = guion.stringField("sha256") ?: return null
        // Only the sha is required: sha-only consumers (package
        // freshness by hash) must not depend on the file field.
        val scriptFile = guion.stringField("file") ?: ""
        val account = guion.stringField("cuenta") ?: ""
        val voz = root["voz"] as? JsonObject
        val wpm = voz?.doubleField("wpm_est")
        val duration = (root["timeline"] as? JsonObject)?.doubleField("duracion_s")
        val posters = (root["posters"] as? kotlinx.serialization.json.JsonArray)
            ?.mapNotNull { ((it as? JsonObject)?.get("file") as? JsonPrimitive)?.contentOrNull }
            ?: emptyList()
        return ManifestEntry(
            folder = folder,
            sha256 = sha,
            scriptFile = scriptFile,
            account = account,
            wpmEst = wpm,
            durationS = duration,
            voiceId = voz?.stringField("vozId"),
            posters = posters,
            voiceZai = voz?.stringField("zai_voice"),
            voiceSpeed = voz?.doubleField("speed"),
            voiceWpm = voz?.doubleField("wpm_est"),
        )
    }

    fun sha256Hex(file: Path): String {
        val digest = MessageDigest.getInstance("SHA-256")
        digest.update(Files.readAllBytes(file))
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun JsonObject.stringField(name: String): String? =
        ((this[name]) as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }

    private fun JsonObject.doubleField(name: String): Double? =
        ((this[name]) as? JsonPrimitive)?.doubleOrNull
}
