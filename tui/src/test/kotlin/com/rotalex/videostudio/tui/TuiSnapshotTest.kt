package com.rotalex.videostudio.tui

import com.rotalex.videostudio.core.domain.Account
import com.rotalex.videostudio.core.domain.AccountBundle
import com.rotalex.videostudio.core.domain.AccountValidation
import com.rotalex.videostudio.core.domain.BoardFinding
import com.rotalex.videostudio.core.domain.BoardReport
import com.rotalex.videostudio.core.domain.HardwareDevice
import com.rotalex.videostudio.core.domain.HardwareProfile
import com.rotalex.videostudio.core.domain.LegacyImportResult
import com.rotalex.videostudio.core.domain.MatrixData
import com.rotalex.videostudio.core.domain.TandaStatusReport
import com.rotalex.videostudio.core.domain.ports.AccountStore
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TuiSnapshotTest {

    private class FakeAccountStore(
        private val accounts: List<Account>,
    ) : AccountStore {
        override fun list(): List<Account> = accounts

        override fun get(id: String): AccountBundle? = null

        override fun create(bundle: AccountBundle): Unit = throw UnsupportedOperationException()

        override fun update(id: String, bundle: AccountBundle): Unit =
            throw UnsupportedOperationException()

        override fun delete(id: String): Unit = throw UnsupportedOperationException()

        override fun validate(bundle: AccountBundle): AccountValidation =
            AccountValidation(valid = true)

        override fun exportBundle(id: String): ByteArray = byteArrayOf()

        override fun importBundle(bytes: ByteArray, force: Boolean): AccountBundle =
            throw UnsupportedOperationException()

        override fun importLegacy(payload: Path, force: Boolean): LegacyImportResult =
            throw UnsupportedOperationException()
    }

    private fun account(id: String): Account = Account(
        id = id,
        label = "Label $id",
        seed = "seed",
        variant = "main",
        voiceId = "voice-1",
    )

    private fun board(): BoardReport = BoardReport(
        matrix = MatrixData(
            accounts = 1,
            scripts = 2,
            current = listOf("pkg-a"),
            withoutPackage = listOf("pkg-b"),
        ),
        series = emptyList(),
        protection = mapOf("tool-x" to 1),
        metricsRows = 0,
        newLayer = emptyMap(),
        findings = listOf(
            BoardFinding("FAIL", "T-abierto-tool-x", "broken thing"),
            BoardFinding("WARN", "T-note", "just a note"),
        ),
    )

    private fun service(
        root: Path,
        accounts: List<Account>,
        boardProvider: () -> BoardReport = { board() },
        jobs: List<TuiJob> = listOf(
            TuiJob(id = "job-1", state = "running", target = "colab", session = "s1"),
            TuiJob(id = "job-2", state = "done", target = "local"),
        ),
    ): TuiSnapshotService = TuiSnapshotService(
        workspaceRoot = root,
        accountStore = FakeAccountStore(accounts),
        boardProvider = boardProvider,
        tandaProvider = {
            TandaStatusReport(
                upToDate = listOf(
                    com.rotalex.videostudio.core.domain.TandaEntry("a.yaml", "a", "ok"),
                ),
                pending = emptyList(),
                warnings = listOf("one warning"),
            )
        },
        hardwareProvider = {
            HardwareProfile(
                os = "Linux",
                arch = "x86_64",
                cpuCores = 8,
                ramGb = 16.0,
                devices = listOf(HardwareDevice(name = "GPU0", kind = "gpu")),
            )
        },
        jobsProvider = { jobs },
        clock = { 42L },
    )

    @Test
    fun `snapshot maps accounts board tanda jobs and hardware`() {
        val snapshot = service(
            root = Path.of("/ws"),
            accounts = listOf(account("acc-a")),
        ).snapshot()

        assertEquals(Path.of("/ws").toString(), snapshot.workspaceRoot)
        assertEquals(42L, snapshot.generatedAtEpochMs)
        assertEquals(
            listOf(TuiAccount(id = "acc-a", label = "Label acc-a", status = "active")),
            snapshot.accounts,
        )
        assertEquals(1, snapshot.board?.accounts)
        assertEquals(listOf("pkg-b"), snapshot.board?.withoutPackage)
        assertEquals(1, snapshot.tanda?.upToDate)
        assertEquals(0, snapshot.tanda?.pending)
        assertEquals(2, snapshot.jobs.size)
        assertEquals("GPU0 (gpu)", snapshot.hardware?.devices?.single())
        assertEquals(listOf("T-abierto-tool-x — broken thing"), snapshot.gateAlerts)
        assertTrue(snapshot.errors.isEmpty())
        val cancel = snapshot.actions.single { it.id == "cancel-job" }
        assertTrue(cancel.enabled)
        assertEquals("job-1", cancel.detail)
    }

    @Test
    fun `zero accounts cancel disabled without active job and plain render shows empty state`() {
        val snapshot = service(
            root = Path.of("/ws"),
            accounts = emptyList(),
            jobs = listOf(TuiJob(id = "job-9", state = "done", target = "local")),
        ).snapshot()

        assertTrue(snapshot.accounts.isEmpty())
        val cancel = snapshot.actions.single { it.id == "cancel-job" }
        assertFalse(cancel.enabled)
        assertEquals("no active job selected", cancel.detail)

        val plain = renderTuiPlain(snapshot)
        assertTrue(plain.contains("account add ID"), plain)
        assertTrue(plain.contains("account import FILE.zip"), plain)
        assertTrue(plain.contains("FAIL T-abierto-tool-x — broken thing"), plain)
        assertTrue(plain.contains("ALERT T-abierto-tool-x — broken thing"), plain)
        assertTrue(plain.contains("job-9  done  local"), plain)
        assertTrue(plain.contains("Linux x86_64 · 8 cores · 16.0 GB RAM"), plain)
        assertTrue(plain.contains("Tanda: 1 up to date · 0 pending"), plain)
    }

    @Test
    fun `board failure degrades to a recorded error instead of throwing`() {
        val snapshot = service(
            root = Path.of("/ws"),
            accounts = listOf(account("acc-a")),
            boardProvider = { throw IllegalStateException("boom") },
        ).snapshot()

        assertEquals(null, snapshot.board)
        assertTrue(snapshot.gateAlerts.isEmpty())
        assertEquals(listOf("board: boom"), snapshot.errors)
        assertTrue(renderTuiPlain(snapshot).contains("(board unavailable)"))
    }

    @Test
    fun `job reader parses persisted records and skips malformed ones`() {
        val root = Files.createTempDirectory("tui-jobs")
        try {
            val goodDir = root.resolve("jobs/job-1")
            Files.createDirectories(goodDir)
            Files.writeString(
                goodDir.resolve("job.json"),
                """{"id":"job-1","state":"running","target":"colab","session":"s1"}""",
            )
            val badDir = root.resolve("jobs/job-2")
            Files.createDirectories(badDir)
            Files.writeString(badDir.resolve("job.json"), "not json")

            assertEquals(
                listOf(TuiJob(id = "job-1", state = "running", target = "colab", session = "s1")),
                TuiJobReader.read(root),
            )
        } finally {
            root.toFile().deleteRecursively()
        }
    }
}
