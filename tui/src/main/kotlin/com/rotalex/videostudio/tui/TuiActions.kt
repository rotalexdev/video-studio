package com.rotalex.videostudio.tui

import com.rotalex.videostudio.core.domain.BoardReport
import com.rotalex.videostudio.core.domain.ports.AccountStore
import com.rotalex.videostudio.core.engine.board.BoardBuilder
import com.rotalex.videostudio.core.engine.pipeline.PipelinePlanner
import com.rotalex.videostudio.remote.RemoteJobRecords
import java.nio.file.Path
import kotlinx.serialization.Serializable

/** The outcome of one executed TUI action. */
@Serializable
data class TuiActionResult(
    val actionId: String,
    val ok: Boolean,
    val message: String,
    val detail: String = "",
)

private val TERMINAL_STATES = setOf("done", "failed", "cancelled", "canceled")

/**
 * Executes the §11 action catalog declared on the snapshot.
 *
 * Job actions reuse the shared [RemoteJobRecords] persistence (moved to
 * `:remote` so CLI, studio and TUI operate on the same records, mirroring
 * `job cancel`/`job show` semantics). `pipeline-daily` runs the same
 * planner the CLI exposes — pipeline execution is plan/dry-run only
 * today, exactly like `pipeline daily` itself. `open-studio` reports how
 * to start the server; opening a browser needs the serve lifecycle and
 * stays a follow-up.
 */
class TuiActionExecutor(
    private val workspaceRoot: Path,
    private val pipelineDailyProvider: () -> String,
    private val boardProvider: () -> BoardReport,
) {
    constructor(
        workspaceRoot: Path,
        accountStore: AccountStore,
        payloadRoot: Path = workspaceRoot,
    ) : this(
        workspaceRoot = workspaceRoot,
        pipelineDailyProvider = {
            val accounts = accountStore.list().size
            val report = PipelinePlanner().buildReport(
                stages = listOf("pre-render", "daily"),
                accounts = accounts,
                dryRun = true,
            )
            val available = report.steps.count { it.available }
            "Pipeline plan (dry-run): ${report.steps.size} steps " +
                "($available available, ${report.steps.size - available} planned) · $accounts accounts"
        },
        boardProvider = { BoardBuilder().build(payloadRoot) },
    )

    fun execute(actionId: String, jobId: String? = null): TuiActionResult = when (actionId) {
        "pipeline-daily" -> runProvider(actionId) { pipelineDailyProvider() }
        "board" -> runProvider(actionId) {
            val board = boardProvider()
            "Board: ${board.matrix.accounts} accounts · ${board.matrix.scripts} scripts · " +
                "${board.matrix.current.size} with current package · " +
                "${board.findings.size} open failures"
        }
        "open-job" -> openJob(jobId)
        "cancel-job" -> cancelJob(jobId)
        "open-studio" -> TuiActionResult(
            actionId = actionId,
            ok = true,
            message = "Studio server: start it with: video-studio studio serve",
            detail = "Then open the printed URL in your browser.",
        )
        else -> TuiActionResult(
            actionId = actionId,
            ok = false,
            message = "unknown action: $actionId",
        )
    }

    private fun runProvider(actionId: String, block: () -> String): TuiActionResult =
        runCatching { block() }.fold(
            onSuccess = { message ->
                TuiActionResult(actionId = actionId, ok = true, message = message)
            },
            onFailure = { error ->
                TuiActionResult(
                    actionId = actionId,
                    ok = false,
                    message = error.message ?: error.toString(),
                )
            },
        )

    private fun openJob(jobId: String?): TuiActionResult {
        if (jobId.isNullOrBlank()) {
            return TuiActionResult(
                actionId = "open-job",
                ok = false,
                message = "open-job requires a job id (--job <id>)",
            )
        }
        val record = RemoteJobRecords.read(workspaceRoot, jobId)
            ?: return TuiActionResult(
                actionId = "open-job",
                ok = false,
                message = "job not found: $jobId",
            )
        val session = record.session?.let { "  session=$it" } ?: ""
        val logTail = RemoteJobRecords.logs(workspaceRoot, jobId)
            .lineSequence()
            .filter { it.isNotBlank() }
            .toList()
            .takeLast(5)
            .joinToString("\n")
        return TuiActionResult(
            actionId = "open-job",
            ok = true,
            message = "${record.id}  ${record.state}  ${record.target}$session",
            detail = logTail,
        )
    }

    private fun cancelJob(jobId: String?): TuiActionResult {
        if (jobId.isNullOrBlank()) {
            return TuiActionResult(
                actionId = "cancel-job",
                ok = false,
                message = "cancel-job requires a job id (--job <id>)",
            )
        }
        val record = RemoteJobRecords.read(workspaceRoot, jobId)
            ?: return TuiActionResult(
                actionId = "cancel-job",
                ok = false,
                message = "job not found: $jobId",
            )
        if (record.state.lowercase() in TERMINAL_STATES) {
            return TuiActionResult(
                actionId = "cancel-job",
                ok = false,
                message = "job $jobId already ${record.state}",
            )
        }
        RemoteJobRecords.updateState(workspaceRoot, jobId, "cancelled")
        RemoteJobRecords.appendLog(workspaceRoot, jobId, "cancelled")
        return TuiActionResult(
            actionId = "cancel-job",
            ok = true,
            message = "job $jobId: cancelled",
        )
    }
}
