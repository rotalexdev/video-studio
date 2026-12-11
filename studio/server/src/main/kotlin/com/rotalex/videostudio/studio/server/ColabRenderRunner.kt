package com.rotalex.videostudio.studio.server

import com.rotalex.videostudio.remote.ProcessColabCli
import com.rotalex.videostudio.remote.ColabConfig
import com.rotalex.videostudio.remote.ColabJobRunner
import com.rotalex.videostudio.remote.ExecutionTarget
import com.rotalex.videostudio.remote.JobEvent
import com.rotalex.videostudio.remote.JobId
import com.rotalex.videostudio.remote.JobSpec
import java.nio.file.Files
import java.nio.file.Path
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext

/**
 * Production Colab-backed [RenderRunner]: bundles the render
 * inputs, submits them through `ColabJobRunner` over the real
 * `colab` binary, forwards progress, and returns the artifact
 * names present in the downloaded package.
 */
class ColabRenderRunner(
    private val workspaceRoot: Path,
    private val session: String = "video-studio",
    private val cli: ProcessColabCli = ProcessColabCli(),
) : RenderRunner {

    override fun run(
        spec: RenderSpec,
        packageDir: Path,
        onProgress: (Double, String) -> Unit,
    ): List<String> = runBlocking {
        val runner = ColabJobRunner(cli, workspaceRoot = workspaceRoot)
        try {
            val jobSpec = JobSpec(
                id = "render-${spec.slug}",
                target = ExecutionTarget.Colab(ColabConfig(session = session)),
                command = listOf(
                    "video-studio", "render", "video",
                    workspaceRoot.relativize(spec.script).toString(),
                    "--narration", workspaceRoot.relativize(spec.narration).toString(),
                    "--slug", spec.slug,
                ),
                inputs = listOf(
                    workspaceRoot.relativize(spec.script).toString(),
                    workspaceRoot.relativize(spec.narration).toString(),
                ),
                outputs = listOf("jobs/render-${spec.slug}/**"),
            )
            val id: JobId = runner.submit(jobSpec)
            val terminal = runner.monitor(id)
                .filter { it is JobEvent.Done || it is JobEvent.Failed || it is JobEvent.Cancelled }
                .first()
            withContext(NonCancellable) {
                runner.download(id, packageDir)
            }
            when (terminal) {
                is JobEvent.Done -> {
                    onProgress(1.0, "done")
                    listOf("render.mp4", "render_report.json")
                        .filter { Files.isRegularFile(packageDir.resolve(it)) }
                }
                is JobEvent.Failed -> throw IllegalStateException(terminal.error)
                else -> throw IllegalStateException("colab render cancelled")
            }
        } finally {
            runner.close()
        }
    }
}
