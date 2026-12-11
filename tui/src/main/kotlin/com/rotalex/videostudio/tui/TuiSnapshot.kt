package com.rotalex.videostudio.tui

import com.rotalex.videostudio.core.domain.BoardReport
import com.rotalex.videostudio.core.domain.HardwareProfile
import com.rotalex.videostudio.core.domain.TandaStatusReport
import com.rotalex.videostudio.core.domain.ports.AccountStore
import com.rotalex.videostudio.core.engine.audio.HardwareProbe
import com.rotalex.videostudio.core.engine.board.BoardBuilder
import com.rotalex.videostudio.core.engine.status.TandaStatusChecker
import java.nio.file.Files
import java.nio.file.Path
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/**
 * Immutable view models of one workspace snapshot.
 *
 * The snapshot is the single read model behind both renderers (Mosaic and
 * the plain Mordant fallback) and the `--json` output, so every surface
 * shows exactly the same information.
 */
@Serializable
data class TuiAccount(
    val id: String,
    val label: String,
    val status: String,
)

@Serializable
data class TuiFinding(
    val severity: String,
    val rule: String,
    val detail: String,
)

@Serializable
data class TuiBoard(
    val accounts: Int,
    val scripts: Int,
    val currentPackages: Int,
    val withoutPackage: List<String>,
    val protection: Map<String, Int>,
    val findings: List<TuiFinding>,
)

@Serializable
data class TuiTanda(
    val upToDate: Int,
    val pending: Int,
    val warnings: List<String>,
)

@Serializable
data class TuiJob(
    val id: String,
    val state: String,
    val target: String,
    val session: String? = null,
)

/** One declared action of the §11 catalog; execution is wired by a later unit. */
@Serializable
data class TuiAction(
    val id: String,
    val label: String,
    val enabled: Boolean,
    val detail: String,
)

@Serializable
data class TuiHardware(
    val os: String,
    val arch: String,
    val cpuCores: Int,
    val ramGb: Double,
    val devices: List<String>,
)

@Serializable
data class TuiSnapshot(
    val workspaceRoot: String,
    val generatedAtEpochMs: Long,
    val accounts: List<TuiAccount>,
    val board: TuiBoard? = null,
    val tanda: TuiTanda? = null,
    val jobs: List<TuiJob> = emptyList(),
    val hardware: TuiHardware? = null,
    val gateAlerts: List<String> = emptyList(),
    val errors: List<String> = emptyList(),
    val actions: List<TuiAction> = emptyList(),
)

private val TERMINAL_JOB_STATES = setOf("done", "failed", "cancelled", "canceled")

/**
 * Builds a [TuiSnapshot] from the same services the CLI consumes: the
 * shared [AccountStore], [BoardBuilder], [TandaStatusChecker] and
 * [HardwareProbe]. Every provider is injected so tests run entirely on
 * fakes, and every provider failure degrades to a recorded error line in
 * the snapshot instead of throwing.
 */
class TuiSnapshotService(
    private val workspaceRoot: Path,
    private val accountStore: AccountStore,
    private val boardProvider: () -> BoardReport,
    private val tandaProvider: () -> TandaStatusReport,
    private val hardwareProvider: () -> HardwareProfile,
    private val jobsProvider: () -> List<TuiJob>,
    private val clock: () -> Long = { System.currentTimeMillis() },
) {
    constructor(
        workspaceRoot: Path,
        accountStore: AccountStore,
        payloadRoot: Path = workspaceRoot,
    ) : this(
        workspaceRoot = workspaceRoot,
        accountStore = accountStore,
        boardProvider = { BoardBuilder().build(payloadRoot) },
        tandaProvider = { TandaStatusChecker().check(payloadRoot) },
        hardwareProvider = { HardwareProbe().probe() },
        jobsProvider = { TuiJobReader.read(workspaceRoot) },
    )

    fun snapshot(): TuiSnapshot {
        val errors = mutableListOf<String>()

        val accounts = runCatching {
            accountStore.list().map { account ->
                TuiAccount(
                    id = account.id,
                    label = account.label,
                    status = account.status.name.lowercase(),
                )
            }
        }.onFailure { error -> errors += "accounts: ${error.message ?: error}" }
            .getOrDefault(emptyList())

        val board = runCatching {
            boardProvider().let { report ->
                TuiBoard(
                    accounts = report.matrix.accounts,
                    scripts = report.matrix.scripts,
                    currentPackages = report.matrix.current.size,
                    withoutPackage = report.matrix.withoutPackage,
                    protection = report.protection,
                    findings = report.findings.map { finding ->
                        TuiFinding(finding.severity, finding.rule, finding.detail)
                    },
                )
            }
        }.onFailure { error -> errors += "board: ${error.message ?: error}" }
            .getOrNull()

        val tanda = runCatching {
            tandaProvider().let { report ->
                TuiTanda(
                    upToDate = report.upToDate.size,
                    pending = report.pending.size,
                    warnings = report.warnings,
                )
            }
        }.onFailure { error -> errors += "tanda: ${error.message ?: error}" }
            .getOrNull()

        val jobs = runCatching { jobsProvider() }
            .onFailure { error -> errors += "jobs: ${error.message ?: error}" }
            .getOrDefault(emptyList())

        val hardware = runCatching {
            hardwareProvider().let { profile ->
                TuiHardware(
                    os = profile.os,
                    arch = profile.arch,
                    cpuCores = profile.cpuCores,
                    ramGb = profile.ramGb,
                    devices = profile.devices.map { "${it.name} (${it.kind})" },
                )
            }
        }.onFailure { error -> errors += "hardware: ${error.message ?: error}" }
            .getOrNull()

        val gateAlerts = board?.findings
            ?.filter { it.severity.equals("FAIL", ignoreCase = true) }
            ?.map { "${it.rule} — ${it.detail}" }
            ?: emptyList()

        val activeJob = jobs.firstOrNull { it.state.lowercase() !in TERMINAL_JOB_STATES }

        return TuiSnapshot(
            workspaceRoot = workspaceRoot.toString(),
            generatedAtEpochMs = clock(),
            accounts = accounts,
            board = board,
            tanda = tanda,
            jobs = jobs,
            hardware = hardware,
            gateAlerts = gateAlerts,
            errors = errors,
            actions = listOf(
                TuiAction(
                    id = "pipeline-daily",
                    label = "Start pipeline daily",
                    enabled = true,
                    detail = "video-studio pipeline daily",
                ),
                TuiAction(
                    id = "board",
                    label = "View board",
                    enabled = true,
                    detail = "video-studio board",
                ),
                TuiAction(
                    id = "open-job",
                    label = "Open job",
                    enabled = jobs.isNotEmpty(),
                    detail = jobs.firstOrNull()?.id ?: "no jobs recorded",
                ),
                TuiAction(
                    id = "cancel-job",
                    label = "Cancel job",
                    enabled = activeJob != null,
                    detail = activeJob?.id ?: "no active job selected",
                ),
                TuiAction(
                    id = "open-studio",
                    label = "Open studio in browser",
                    enabled = true,
                    detail = "video-studio studio serve",
                ),
            ),
        )
    }
}

/**
 * Tolerant reader of the persisted `jobs/<id>/job.json` records shared by
 * the CLI remote records and the studio server. Only the fields the TUI
 * shows are read; malformed records are skipped.
 */
object TuiJobReader {
    fun read(workspaceRoot: Path): List<TuiJob> {
        val jobsDir = workspaceRoot.resolve("jobs")
        if (!Files.isDirectory(jobsDir)) return emptyList()
        return Files.list(jobsDir).use { stream ->
            stream
                .filter { Files.isDirectory(it) }
                .sorted()
                .toList()
                .mapNotNull { dir -> parse(dir) }
        }
    }

    private fun parse(dir: Path): TuiJob? {
        val file = dir.resolve("job.json")
        if (!Files.isRegularFile(file)) return null
        val root = runCatching {
            Json.parseToJsonElement(Files.readString(file)) as? JsonObject
        }.getOrNull() ?: return null
        return TuiJob(
            id = root.stringField("id") ?: dir.fileName.toString(),
            // Remote CLI records carry `state`; studio server jobs carry `status`.
            state = root.stringField("state") ?: root.stringField("status") ?: "unknown",
            target = root.stringField("target") ?: "local",
            session = root.stringField("session"),
        )
    }

    private fun JsonObject.stringField(name: String): String? =
        ((this[name]) as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
}
