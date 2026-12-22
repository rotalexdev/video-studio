package com.rotalex.videostudio.cli

import com.github.ajalt.clikt.core.CliktCommand
import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.core.ProgramResult
import com.github.ajalt.clikt.core.subcommands
import com.github.ajalt.clikt.parameters.arguments.argument
import com.github.ajalt.clikt.parameters.arguments.convert
import com.github.ajalt.clikt.parameters.arguments.multiple
import com.github.ajalt.clikt.parameters.options.default
import com.github.ajalt.clikt.parameters.options.flag
import com.github.ajalt.clikt.parameters.options.convert
import com.github.ajalt.clikt.parameters.options.help
import com.github.ajalt.clikt.parameters.options.multiple
import com.github.ajalt.clikt.parameters.options.option
import com.github.ajalt.clikt.parameters.options.required
import com.github.ajalt.clikt.parameters.types.double
import com.github.ajalt.clikt.parameters.types.int
import com.rotalex.videostudio.core.data.Workspace
import com.rotalex.videostudio.remote.BundleBuilder
import com.rotalex.videostudio.remote.ColabConfig
import com.rotalex.videostudio.remote.ColabJobRunner
import com.rotalex.videostudio.remote.ExecutionTarget
import com.rotalex.videostudio.remote.JobEvent
import com.rotalex.videostudio.remote.JobId
import com.rotalex.videostudio.remote.JobSpec
import com.rotalex.videostudio.remote.ProcessColabCli
import com.rotalex.videostudio.remote.RemoteJobRecord
import com.rotalex.videostudio.remote.RemoteJobRecords
import java.io.ByteArrayOutputStream
import java.nio.file.Files
import java.nio.file.Path
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** `remote` command group (§10.1). */
class RemoteCommand : CliktCommand(name = "remote") {
    override fun help(context: Context): String = "Remote Colab execution (remote colab)."

    override fun run() = Unit
}

/** `remote colab` command group: Colab session operations. */
class RemoteColabCommand : CliktCommand(name = "colab") {
    override fun help(context: Context): String = "Colab sessions: new, run, exec, upload, download, stop, status."

    override fun run() = Unit
}

private fun colabCli(): ProcessColabCli = ProcessColabCli()

private fun CliktCommand.remoteError(message: String): Nothing {
    echo(message)
    throw ProgramResult(6)
}

private fun CliktCommand.checked(code: Int, action: String) {
    if (code != 0) remoteError("$action failed (exit $code)")
}

/** `remote colab new --session <s> [--gpu <t>] [--tpu <t>] [--high-mem]` */
class RemoteColabNewCommand : CliktCommand(name = "new") {
    override fun help(context: Context): String = "Create a Colab session."

    private val session by option("--session").required().help("Colab session id.")
    private val gpu by option("--gpu").help("Colab GPU type (forwarded to the colab CLI).")
    private val tpu by option("--tpu").help("Colab TPU type (forwarded to the colab CLI).")
    private val highMem by option("--high-mem").flag().help("Request a high-memory Colab runtime.")

    override fun run() {
        val command = mutableListOf("new", "-s", session)
        gpu?.let { command += listOf("--gpu", it) }
        tpu?.let { command += listOf("--tpu", it) }
        if (highMem) command += "--high-mem"
        checked(colabCli().run(command), "colab new")
        echo("session: $session")
    }
}

/** `remote colab exec --session <s> -- <command…>` */
class RemoteColabExecCommand : CliktCommand(name = "exec") {
    override fun help(context: Context): String = "Execute a command in a Colab session."

    private val session by option("--session").required().help("Colab session id.")
    private val args: List<String> by argument().multiple()

    override fun run() {
        if (args.isEmpty()) {
            echo("exec requires a command after --")
            throw ProgramResult(5)
        }
        checked(colabCli().run(listOf("exec", "-s", session, "--") + args), "colab exec")
    }
}

/** `remote colab upload --session <s> --local <zip> --remote <path>` */
class RemoteColabUploadCommand : CliktCommand(name = "upload") {
    override fun help(context: Context): String = "Upload files to a Colab session."

    private val session by option("--session").required().help("Colab session id.")
    private val local by option("--local").required()
    private val remote by option("--remote").required()

    override fun run() {
        val zipFile = Path.of(local)
        if (!Files.isRegularFile(zipFile)) {
            echo("local bundle not found: $local")
            throw ProgramResult(5)
        }
        val bytes = Files.readAllBytes(zipFile)
        checked(colabCli().upload(session, bytes, remote), "colab upload")
        echo("uploaded: $local -> $remote")
    }
}

/** `remote colab download --session <s> --remote <path> --local <path>` */
class RemoteColabDownloadCommand : CliktCommand(name = "download") {
    override fun help(context: Context): String = "Download results from a Colab session."

    private val session by option("--session").required().help("Colab session id.")
    private val remote by option("--remote").required()
    private val local by option("--local").required()

    override fun run() {
        val bytes = try {
            colabCli().download(session, remote)
        } catch (error: Exception) {
            remoteError(error.message ?: "colab download failed")
        }
        val dest = Path.of(local)
        dest.parent?.let { Files.createDirectories(it) }
        Files.write(dest, bytes)
        echo("downloaded: $remote -> $local (${bytes.size} bytes)")
    }
}

/** `remote colab stop --session <s>` */
class RemoteColabStopCommand : CliktCommand(name = "stop") {
    override fun help(context: Context): String = "Stop a Colab session."

    private val session by option("--session").required().help("Colab session id.")

    override fun run() {
        checked(colabCli().stop(session), "colab stop")
        echo("stopped: $session")
    }
}

/** `remote colab status --session <s>` — pass-through to the binary. */
class RemoteColabStatusCommand : CliktCommand(name = "status") {
    override fun help(context: Context): String = "Report Colab session status."

    private val session by option("--session").required().help("Colab session id.")

    override fun run() {
        checked(colabCli().run(listOf("status", "-s", session)), "colab status")
    }
}

/** `remote colab usage` — pass-through to the binary. */
class RemoteColabUsageCommand : CliktCommand(name = "usage") {
    override fun help(context: Context): String = "Report Colab quota usage."

    override fun run() {
        checked(colabCli().run(listOf("usage")), "colab usage")
    }
}

/**
 * `remote colab run --session <s> [--gpu <t>] [--tpu <t>] [--high-mem] [--keep]
 * --input <path>… -- <command…>` — bundle the inputs, submit the
 * job to Colab, stream its events, and keep the record under
 * `jobs/<id>/`. Ids are `job-<session>-<n>` by next free index.
 */
class RemoteColabRunCommand : CliktCommand(name = "run") {
    override fun help(context: Context): String = "Run a render job on Colab end to end."

    private val session by option("--session").required().help("Colab session id.")
    private val gpu by option("--gpu").help("Colab GPU type (forwarded to the colab CLI).")
    private val tpu by option("--tpu").help("Colab TPU type (forwarded to the colab CLI).")
    private val highMem by option("--high-mem").flag().help("Request a high-memory Colab runtime.")
    private val keep by option("--keep").flag()
    private val inputs: List<String> by option("--input").multiple()
    private val timeout by option("--timeout").int().default(3600)
    private val args: List<String> by argument().multiple()

    override fun run() {
        if (args.isEmpty()) {
            echo("run requires a command after --")
            throw ProgramResult(5)
        }
        val root = Workspace.detect().root
        val id = nextJobId(root, session)
        val spec = JobSpec(
            id = id,
            target = ExecutionTarget.Colab(
                ColabConfig(session = session, gpu = gpu, tpu = tpu, highMem = highMem, keep = keep),
            ),
            command = args.toList(),
            inputs = inputs.toList(),
            timeoutSeconds = timeout.toLong(),
        )
        val buffer = ByteArrayOutputStream()
        val sha = try {
            BundleBuilder.build(spec, root, buffer)
        } catch (error: IllegalArgumentException) {
            echo(error.message)
            throw ProgramResult(5)
        }
        val record = RemoteJobRecord.fromSpec(spec, sha)
        RemoteJobRecords.write(root, record)
        val runner = ColabJobRunner(ProcessColabCli(), workspaceRoot = root)
        try {
            val outcome = runBlocking {
                val jobId = runner.submit(spec)
                runner.monitor(jobId).toList()
            }
            outcome.forEach { event ->
                RemoteJobRecords.appendLog(root, id, event.stateName)
                echo("job $id: ${event.stateName}")
            }
            val last = outcome.lastOrNull()
            when (last) {
                is JobEvent.Done -> {
                    RemoteJobRecords.updateState(root, id, "done")
                    echo("job $id: done -> jobs/$id")
                }
                is JobEvent.Failed -> {
                    RemoteJobRecords.updateState(root, id, "failed")
                    echo("job $id: failed (${last.error})")
                    throw ProgramResult(6)
                }
                else -> {
                    RemoteJobRecords.updateState(root, id, last?.stateName ?: "unknown")
                    throw ProgramResult(6)
                }
            }
        } finally {
            runner.close()
        }
    }

    private fun nextJobId(root: Path, session: String): String {
        val existing = RemoteJobRecords.list(root).map { it.id }.toSet()
        var n = 1
        while ("job-$session-$n" in existing) n++
        return "job-$session-$n"
    }
}

/** `job` command group (§10.1): persisted job records. */
class JobCommand : CliktCommand(name = "job") {
    override fun help(context: Context): String = "Persisted job records: list, show, logs and cancel."

    override fun run() = Unit
}

/** `job list [--json]` */
class JobListCommand : CliktCommand(name = "list") {
    override fun help(context: Context): String = "List persisted job records."

    private val jsonFlag by option("--json").flag()

    override fun run() {
        val root = Workspace.detect().root
        val records = RemoteJobRecords.list(root)
        if (jsonFlag) {
            echo(Json { prettyPrint = true; encodeDefaults = true }.encodeToString(records))
        } else if (records.isEmpty()) {
            echo("no jobs yet")
        } else {
            records.forEach { record ->
                echo("${record.id} ${record.state} ${record.target}" +
                    (record.session?.let { " session=$it" } ?: ""))
            }
        }
    }
}

/** `job show <id> [--json]` */
class JobShowCommand : CliktCommand(name = "show") {
    override fun help(context: Context): String = "Show one job record."

    private val id by argument("id")
    private val jsonFlag by option("--json").flag()

    override fun run() {
        val root = Workspace.detect().root
        val record = RemoteJobRecords.read(root, id) ?: run {
            echo("job not found: $id")
            throw ProgramResult(5)
        }
        echo(record.toJson())
    }
}

/** `job logs <id>` */
class JobLogsCommand : CliktCommand(name = "logs") {
    override fun help(context: Context): String = "Show one job log."

    private val id by argument("id")

    override fun run() {
        val root = Workspace.detect().root
        val text = RemoteJobRecords.logs(root, id)
        if (text.isEmpty()) {
            echo("no logs for job: $id")
        } else {
            echo(text.trimEnd())
        }
    }
}

/** `job cancel <id>` — marks the persisted record cancelled. */
class JobCancelCommand : CliktCommand(name = "cancel") {
    override fun help(context: Context): String = "Cancel a persisted job record."

    private val id by argument("id")

    override fun run() {
        val root = Workspace.detect().root
        if (RemoteJobRecords.read(root, id) == null) {
            echo("job not found: $id")
            throw ProgramResult(5)
        }
        RemoteJobRecords.updateState(root, id, "cancelled")
        RemoteJobRecords.appendLog(root, id, "cancelled")
        echo("job $id: cancelled")
    }
}

/** `remote colab …` tree (registered on the root command). */
fun remoteCommand(): RemoteCommand =
    RemoteCommand().subcommands(
        RemoteColabCommand().subcommands(
            RemoteColabNewCommand(),
            RemoteColabRunCommand(),
            RemoteColabExecCommand(),
            RemoteColabUploadCommand(),
            RemoteColabDownloadCommand(),
            RemoteColabStopCommand(),
            RemoteColabStatusCommand(),
            RemoteColabUsageCommand(),
        ),
    ) as RemoteCommand

/** `job …` tree (registered on the root command). */
fun jobCommand(): JobCommand =
    JobCommand().subcommands(
        JobListCommand(),
        JobShowCommand(),
        JobLogsCommand(),
        JobCancelCommand(),
    ) as JobCommand
