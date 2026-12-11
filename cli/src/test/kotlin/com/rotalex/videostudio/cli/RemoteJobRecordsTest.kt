package com.rotalex.videostudio.cli

import com.rotalex.videostudio.remote.ColabConfig
import com.rotalex.videostudio.remote.ExecutionTarget
import com.rotalex.videostudio.remote.JobSpec
import com.rotalex.videostudio.remote.RemoteJobRecord
import com.rotalex.videostudio.remote.RemoteJobRecords
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

class RemoteJobRecordsTest {

    @TempDir
    lateinit var temp: Path

    private fun spec(id: String) = JobSpec(
        id = id,
        target = ExecutionTarget.Colab(ColabConfig(session = "demo", gpu = "T4")),
        command = listOf("video-studio", "render", "video", "demo.yaml"),
        inputs = listOf("demo.yaml"),
    )

    @Test
    fun recordsRoundTripThroughWorkspace() {
        val record = RemoteJobRecord.fromSpec(spec("job-1"))

        RemoteJobRecords.write(temp, record)
        val loaded = RemoteJobRecords.read(temp, "job-1")
        val listed = RemoteJobRecords.list(temp)

        assertEquals(record, loaded)
        assertEquals(listOf("job-1"), listed.map { it.id })
        assertEquals("queued", listed.single().state)
    }

    @Test
    fun stateUpdatesAndLogAppendPersist() {
        RemoteJobRecords.write(temp, RemoteJobRecord.fromSpec(spec("job-2")))

        RemoteJobRecords.updateState(temp, "job-2", "running")
        RemoteJobRecords.appendLog(temp, "job-2", "rendering frame 10")

        val loaded = RemoteJobRecords.read(temp, "job-2")
        assertEquals("running", loaded?.state)
        assertEquals("rendering frame 10\n", RemoteJobRecords.logs(temp, "job-2"))
    }

    @Test
    fun recordJsonCarriesBundleHash() {
        val record = RemoteJobRecord.fromSpec(spec("job-3")).copy(bundleSha256 = "abc123")
        val json = record.toJson()

        assertTrue(json.contains("\"id\": \"job-3\""), json)
        assertTrue(json.contains("\"bundleSha256\": \"abc123\""), json)
        assertTrue(json.contains("\"session\": \"demo\""), json)
    }

    @Test
    fun emptyWorkspaceListsNothing() {
        val root = temp.resolve("fresh")
        assertEquals(emptyList(), RemoteJobRecords.list(root))
        assertEquals(null, RemoteJobRecords.read(root, "nope"))
        assertEquals("", RemoteJobRecords.logs(root, "nope"))
        assertTrue(Files.notExists(root.resolve("jobs")))
    }
}
