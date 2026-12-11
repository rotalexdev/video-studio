package com.rotalex.videostudio.cli

import com.rotalex.videostudio.remote.ColabConfig
import com.rotalex.videostudio.remote.ExecutionTarget
import com.rotalex.videostudio.remote.JobSpec
import java.nio.file.Files
import java.nio.file.Path
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * The persisted per-job record under `<workspace>/jobs/<id>/`:
 * the submitted spec (with the bundle sha256 once built), the
 * latest state name, and free-form fields for log correlation.
 */
@Serializable
data class RemoteJobRecord(
    val id: String,
    val state: String = "queued",
    val target: String = "colab",
    val session: String? = null,
    val command: List<String> = emptyList(),
    val inputs: List<String> = emptyList(),
    val outputs: List<String> = emptyList(),
    val bundleSha256: String? = null,
    val createdAtEpochMs: Long = 0,
) {
    fun toJson(): String = Json { prettyPrint = true; encodeDefaults = true }.encodeToString(this)

    companion object {
        fun fromSpec(spec: JobSpec, bundleSha256: String? = null): RemoteJobRecord {
            val (targetName, session) = when (val target = spec.target) {
                ExecutionTarget.Local -> "local" to null
                is ExecutionTarget.Colab -> "colab" to target.config.session
            }
            return RemoteJobRecord(
                id = spec.id,
                state = "queued",
                target = targetName,
                session = session,
                command = spec.command,
                inputs = spec.inputs,
                outputs = spec.outputs,
                bundleSha256 = bundleSha256,
                createdAtEpochMs = System.currentTimeMillis(),
            )
        }

        fun fromJson(text: String): RemoteJobRecord =
            Json { ignoreUnknownKeys = true }.decodeFromString(serializer(), text)
    }
}

/** File-backed job records: `jobs/<id>/job.json` + `job.log`. */
object RemoteJobRecords {
    private val json = Json { prettyPrint = true; encodeDefaults = true }

    fun write(workspaceRoot: Path, record: RemoteJobRecord) {
        val dir = jobDir(workspaceRoot, record.id)
        Files.createDirectories(dir)
        Files.writeString(dir.resolve("job.json"), json.encodeToString(record) + "\n")
    }

    fun read(workspaceRoot: Path, id: String): RemoteJobRecord? {
        val file = jobDir(workspaceRoot, id).resolve("job.json")
        if (!Files.isRegularFile(file)) return null
        return runCatching { RemoteJobRecord.fromJson(Files.readString(file)) }.getOrNull()
    }

    fun list(workspaceRoot: Path): List<RemoteJobRecord> {
        val jobsDir = workspaceRoot.resolve("jobs")
        if (!Files.isDirectory(jobsDir)) return emptyList()
        return Files.list(jobsDir).use { stream ->
            stream
                .filter { Files.isDirectory(it) }
                .map { it.fileName.toString() }
                .sorted()
                .mapNotNull { read(workspaceRoot, it) }
                .toList()
        }
    }

    fun updateState(workspaceRoot: Path, id: String, state: String) {
        val current = read(workspaceRoot, id) ?: return
        write(workspaceRoot, current.copy(state = state))
    }

    fun appendLog(workspaceRoot: Path, id: String, line: String) {
        val dir = jobDir(workspaceRoot, id)
        Files.createDirectories(dir)
        Files.writeString(dir.resolve("job.log"), line + "\n", java.nio.file.StandardOpenOption.CREATE, java.nio.file.StandardOpenOption.APPEND)
    }

    fun logs(workspaceRoot: Path, id: String): String {
        val file = jobDir(workspaceRoot, id).resolve("job.log")
        return if (Files.isRegularFile(file)) Files.readString(file) else ""
    }

    private fun jobDir(workspaceRoot: Path, id: String): Path = workspaceRoot.resolve("jobs").resolve(id)
}
