package com.rotalex.videostudio.remote

import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.Serializable

/** Where a job runs. */
@Serializable
sealed interface ExecutionTarget {
    @Serializable
    data object Local : ExecutionTarget

    @Serializable
    data class Colab(val config: ColabConfig) : ExecutionTarget
}

/** Colab session options (`colab new -s <name> [--gpu <type>] [--tpu <type>] [--high-mem]`). */
@Serializable
data class ColabConfig(
    val session: String,
    val gpu: String? = null,
    val tpu: String? = null,
    val highMem: Boolean = false,
    val keep: Boolean = false,
)

/** Stable job identifier (also the idempotency key with the bundle sha256). */
@Serializable
@JvmInline
value class JobId(val value: String)

/**
 * A unit of remote work: CLI command plus workspace inputs to
 * bundle, output globs to collect, environment, timeout and the
 * heartbeat polling cadence used by monitors.
 */
@Serializable
data class JobSpec(
    val id: String,
    val target: ExecutionTarget,
    val command: List<String>,
    val inputs: List<String> = emptyList(),
    val outputs: List<String> = emptyList(),
    val env: Map<String, String> = emptyMap(),
    val timeoutSeconds: Long = 3600,
    val heartbeatIntervalMs: Long = 5_000,
    val artifactBundle: String? = null,
)

/** Progress events emitted by [JobRunner.monitor]. */
@Serializable
sealed interface JobEvent {
    val stateName: String

    @Serializable
    data object Queued : JobEvent { override val stateName: String = "queued" }

    @Serializable
    data class Uploading(val progress: Float = 0f) : JobEvent { override val stateName: String = "uploading" }

    @Serializable
    data object Running : JobEvent { override val stateName: String = "running" }

    @Serializable
    data class Heartbeat(val atEpochMs: Long) : JobEvent { override val stateName: String = "heartbeat" }

    @Serializable
    data object Stale : JobEvent { override val stateName: String = "stale" }

    @Serializable
    data class Downloading(val progress: Float = 0f) : JobEvent { override val stateName: String = "downloading" }

    @Serializable
    data object Done : JobEvent { override val stateName: String = "done" }

    @Serializable
    data class Failed(val error: String) : JobEvent { override val stateName: String = "failed" }

    @Serializable
    data object Cancelled : JobEvent { override val stateName: String = "cancelled" }
}

/** Execution contract shared by local and Colab runners. */
interface JobRunner {
    suspend fun submit(spec: JobSpec): JobId
    fun monitor(id: JobId): Flow<JobEvent>
    suspend fun cancel(id: JobId)
}
