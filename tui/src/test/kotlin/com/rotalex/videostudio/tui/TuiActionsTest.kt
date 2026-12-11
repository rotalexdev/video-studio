package com.rotalex.videostudio.tui

import com.rotalex.videostudio.core.domain.BoardFinding
import com.rotalex.videostudio.core.domain.BoardReport
import com.rotalex.videostudio.core.domain.MatrixData
import com.rotalex.videostudio.remote.RemoteJobRecord
import com.rotalex.videostudio.remote.RemoteJobRecords
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import org.junit.jupiter.api.io.TempDir

class TuiActionsTest {

    @TempDir
    lateinit var root: Path

    private fun executor(
        pipeline: () -> String = { "plan-ok" },
    ): TuiActionExecutor = TuiActionExecutor(
        workspaceRoot = root,
        pipelineDailyProvider = pipeline,
        boardProvider = {
            BoardReport(
                matrix = MatrixData(
                    accounts = 1,
                    scripts = 2,
                    current = listOf("pkg-a"),
                    withoutPackage = emptyList(),
                ),
                series = emptyList(),
                protection = emptyMap(),
                metricsRows = 0,
                newLayer = emptyMap(),
                findings = listOf(BoardFinding("FAIL", "T-x", "broken")),
            )
        },
    )

    private fun writeJob(id: String, state: String) {
        RemoteJobRecords.write(
            root,
            RemoteJobRecord(
                id = id,
                state = state,
                target = "colab",
                session = "s1",
            ),
        )
        RemoteJobRecords.appendLog(root, id, "started")
    }

    @Test
    fun `cancel-job persists cancelled state and log`() {
        writeJob("job-1", state = "running")

        val result = executor().execute("cancel-job", "job-1")

        assertTrue(result.ok, result.message)
        assertEquals("job job-1: cancelled", result.message)
        assertEquals("cancelled", RemoteJobRecords.read(root, "job-1")?.state)
        assertTrue(RemoteJobRecords.logs(root, "job-1").contains("cancelled"))
    }

    @Test
    fun `cancel-job refuses terminal jobs and missing ids`() {
        writeJob("job-2", state = "done")

        val terminal = executor().execute("cancel-job", "job-2")
        assertFalse(terminal.ok)
        assertEquals("job job-2 already done", terminal.message)
        assertEquals("done", RemoteJobRecords.read(root, "job-2")?.state)

        assertFalse(executor().execute("cancel-job", null).ok)
        assertFalse(executor().execute("cancel-job", "").ok)
        val missing = executor().execute("cancel-job", "nope")
        assertFalse(missing.ok)
        assertEquals("job not found: nope", missing.message)
    }

    @Test
    fun `open-job reports the record and its log tail`() {
        writeJob("job-3", state = "running")
        RemoteJobRecords.appendLog(root, "job-3", "frame 10")

        val result = executor().execute("open-job", "job-3")

        assertTrue(result.ok, result.message)
        assertEquals("job-3  running  colab  session=s1", result.message)
        assertTrue(result.detail.contains("started"), result.detail)
        assertTrue(result.detail.contains("frame 10"), result.detail)
        assertFalse(executor().execute("open-job", null).ok)
        assertEquals(
            "job not found: nope",
            executor().execute("open-job", "nope").message,
        )
    }

    @Test
    fun `pipeline-daily board and open-studio execute through providers`() {
        val exec = executor(pipeline = { throw IllegalStateException("no accounts") })

        val failed = exec.execute("pipeline-daily")
        assertFalse(failed.ok)
        assertEquals("no accounts", failed.message)

        val ok = executor(pipeline = { "plan with 3 steps" }).execute("pipeline-daily")
        assertTrue(ok.ok)
        assertEquals("plan with 3 steps", ok.message)

        val board = executor().execute("board")
        assertTrue(board.ok, board.message)
        assertTrue(board.message.contains("1 accounts"), board.message)
        assertTrue(board.message.contains("1 open failures"), board.message)

        val studio = executor().execute("open-studio")
        assertTrue(studio.ok)
        assertTrue(studio.message.contains("studio serve"), studio.message)

        val unknown = executor().execute("bogus")
        assertFalse(unknown.ok)
        assertEquals("unknown action: bogus", unknown.message)
    }

    @Test
    fun `job reader falls back to the studio status field`() {
        val dir = root.resolve("jobs/studio-1")
        Files.createDirectories(dir)
        Files.writeString(
            dir.resolve("job.json"),
            """{"id":"studio-1","status":"done","target":"local"}""",
        )

        assertEquals(
            listOf(TuiJob(id = "studio-1", state = "done", target = "local")),
            TuiJobReader.read(root),
        )
    }
}
