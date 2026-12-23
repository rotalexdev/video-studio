package com.rotalex.videostudio.core.engine.pipeline

import com.rotalex.videostudio.core.accounts.FileAccountStore
import com.rotalex.videostudio.core.domain.Account
import com.rotalex.videostudio.core.domain.AccountBundle
import com.rotalex.videostudio.core.domain.PipelineRunReport
import com.rotalex.videostudio.core.domain.PipelineStepOutcome
import com.rotalex.videostudio.core.domain.StyleBible
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PipelineStepWiringTest {
    @TempDir
    lateinit var temp: Path

    private fun writeScript(payload: Path) {
        val guiones = payload.resolve("fabrica-guiones").resolve("guiones")
        Files.createDirectories(guiones)
        val yaml =
            """
            estilo: concept-drop
            cuenta: riqueza_mental
            duracion: 30
            tema: Atención
            beats:
              - id: definicion
                rol: definicion
                t_in: 0
                t_out: 3
                on_screen: narrative/definition-card
                voz: "Carga cognitiva: lo que procesa tu cabeza hoy."
                broll_cue: archive
            """.trimIndent()
        Files.writeString(guiones.resolve("guion-demo_riqueza_mental.yaml"), yaml)
    }

    private fun storeWithAccount(root: Path): FileAccountStore {
        val store = FileAccountStore(root)
        store.create(
            AccountBundle(
                account =
                    Account(
                        id = "cuenta1",
                        label = "Cuenta 1",
                        seed = "#112233",
                        variant = "v",
                        voiceId = "voz",
                    ),
                bible = StyleBible(account = "cuenta1", name = "Cuenta 1"),
            ),
        )
        return store
    }

    @Test
    fun `build wires the step executors over payload scripts`() {
        val payload = temp.resolve("payload")
        writeScript(payload)
        val store = storeWithAccount(temp.resolve("store-root"))

        val executors = PipelineStepWiring.build(payload, store)

        assertTrue("filtro_palabras" in executors, "missing filtro_palabras executor")
        assertTrue("boveda" in executors, "missing boveda executor")
        assertTrue("tablero" in executors, "missing tablero executor")
        val verdict = executors.getValue("filtro_palabras").execute("filtro_palabras")
        assertTrue(verdict.passed, verdict.detail)
        assertEquals("0 blocking, 0 soft", verdict.detail)
    }

    @Test
    fun `writeReport and readResumeTools roundtrip passed tools`() {
        val payload = temp.resolve("payload")
        val report =
            PipelineRunReport(
                stages = listOf("daily"),
                steps =
                    listOf(
                        PipelineStepOutcome(stage = "daily", tool = "tablero", status = "PASSED"),
                        PipelineStepOutcome(stage = "daily", tool = "doctor", status = "FAILED"),
                    ),
                failures = 1,
            )

        PipelineStepWiring.writeReport(payload, report)

        val written = payload.resolve("fabrica-guiones").resolve("reportes").resolve("pipeline.json")
        assertTrue(Files.isRegularFile(written), "report file must exist")
        assertEquals(setOf("tablero"), PipelineStepWiring.readResumeTools(payload))
    }
}
