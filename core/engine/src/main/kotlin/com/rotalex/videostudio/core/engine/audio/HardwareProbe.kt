package com.rotalex.videostudio.core.engine.audio

import com.rotalex.videostudio.core.domain.HardwareDevice
import com.rotalex.videostudio.core.domain.HardwareProfile
import java.io.File
import java.lang.management.ManagementFactory
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.TimeUnit
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray

/**
 * Locates provider binaries: an explicit configured path wins when it
 * exists and is executable; otherwise PATH entries are searched.
 */
object BinaryLocator {
    fun locate(
        binary: String,
        configuredPath: Path? = null,
        pathEntries: List<Path> = defaultPathEntries(),
    ): Path? {
        if (configuredPath != null) {
            return configuredPath.takeIf { it.isExecutableFile() }
        }
        val direct = Path.of(binary)
        if (direct.fileName.toString() == binary && !Files.isDirectory(direct)) {
            // plain name: fall through to the PATH search below
        } else if (direct.isExecutableFile()) {
            return direct
        }
        for (entry in pathEntries) {
            val candidate = entry.resolve(binary)
            if (candidate.isExecutableFile()) return candidate
        }
        return null
    }

    fun defaultPathEntries(): List<Path> =
        System.getenv("PATH")
            ?.split(File.pathSeparator)
            ?.filter { it.isNotBlank() }
            ?.map { Path.of(it) }
            ?: emptyList()

    private fun Path.isExecutableFile(): Boolean =
        Files.isRegularFile(this) && Files.isExecutable(this)
}

/**
 * Lists audio.cpp devices by running `audiocpp_cli --list-devices --json`.
 * Every failure (missing binary, timeout, malformed output) degrades to
 * an empty list: probing must never crash the doctor.
 */
internal object AudiocppDevices {
    fun list(): List<HardwareDevice> {
        val configured = System.getenv("AUDIOCPP_CLI")
            ?.takeIf { it.isNotBlank() }
            ?.let { Path.of(it) }
        val binary = BinaryLocator.locate("audiocpp_cli", configuredPath = configured)
            ?: return emptyList()
        return try {
            val process = ProcessBuilder(binary.toString(), "--list-devices", "--json")
                .redirectErrorStream(true)
                .start()
            if (!process.waitFor(10, TimeUnit.SECONDS)) {
                process.destroyForcibly()
                return emptyList()
            }
            val output = process.inputStream.bufferedReader().readText()
            parseDevices(output)
        } catch (error: Exception) {
            emptyList()
        }
    }

    internal fun parseDevices(output: String): List<HardwareDevice> {
        val root = try {
            Json.parseToJsonElement(output)
        } catch (error: Exception) {
            return emptyList()
        }
        val items = when (root) {
            is kotlinx.serialization.json.JsonArray -> root.toList()
            is JsonObject -> (root["devices"] as? kotlinx.serialization.json.JsonArray)?.toList().orEmpty()
            else -> emptyList()
        }
        return items.mapNotNull { item ->
            val obj = item as? JsonObject ?: return@mapNotNull null
            val name = obj.stringField("description")
                .ifEmpty { obj.stringField("name") }
                .ifEmpty { obj.stringField("id") }
            if (name.isEmpty()) return@mapNotNull null
            val kind = obj.stringField("type")
                .ifEmpty { obj.stringField("kind") }
                .ifEmpty { obj.stringField("device_type") }
                .ifEmpty { "gpu" }
            HardwareDevice(name = name, kind = kind)
        }
    }

    private fun JsonObject.stringField(name: String): String =
        ((this[name]) as? JsonPrimitive)?.contentOrNull.orEmpty()
}

/**
 * Probes the local machine hardware.
 *
 * Device listing is injectable for tests; the default delegates to
 * `audiocpp_cli --list-devices --json` and degrades to no devices.
 */
class HardwareProbe(
    private val deviceLister: () -> List<HardwareDevice> = { AudiocppDevices.list() },
) {
    fun probe(): HardwareProfile {
        val mxBean = ManagementFactory.getOperatingSystemMXBean()
        val ramGb = (mxBean as? com.sun.management.OperatingSystemMXBean)
            ?.let { it.totalMemorySize / 1_000_000_000.0 }
            ?: 0.0
        val devices = try {
            deviceLister()
        } catch (error: Exception) {
            emptyList()
        }
        return HardwareProfile(
            os = System.getProperty("os.name").orEmpty(),
            arch = System.getProperty("os.arch").orEmpty(),
            cpuCores = Runtime.getRuntime().availableProcessors(),
            ramGb = ramGb,
            devices = devices,
        )
    }
}
