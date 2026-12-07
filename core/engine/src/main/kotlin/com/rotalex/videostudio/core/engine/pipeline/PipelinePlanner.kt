package com.rotalex.videostudio.core.engine.pipeline

import com.charleskorn.kaml.Yaml
import com.charleskorn.kaml.YamlConfiguration
import com.rotalex.videostudio.core.domain.PipelinePlanReport
import com.rotalex.videostudio.core.domain.PipelineStep
import java.nio.file.Files
import java.nio.file.Path
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.decodeFromString

/**
 * Builds pipeline plans from the legacy `pipeline.py` DAG.
 *
 * Stage order is canonical (`pre-render`, `daily`, `weekly`) regardless
 * of selection order. Steps already ported to Kotlin are marked
 * available; the rest stay planned, never silently dropped.
 */
class PipelinePlanner {
    fun plan(stages: Collection<String>): List<PipelineStep> =
        buildReport(stages, accounts = 0, dryRun = true).steps

    fun buildReport(stages: Collection<String>, accounts: Int, dryRun: Boolean): PipelinePlanReport {
        val canonical = canonicalStages(stages)
        return PipelinePlanReport(
            dryRun = dryRun,
            stages = canonical,
            accounts = accounts,
            steps = canonical.flatMap { STEPS.getValue(it) },
        )
    }

    companion object {
        val STAGE_ORDER = listOf("pre-render", "daily", "weekly")

        private fun step(
            stage: String,
            tool: String,
            task: String,
            label: String,
            available: Boolean,
        ): PipelineStep = PipelineStep(
            stage = stage,
            tool = tool,
            task = task,
            label = label,
            available = available,
        )

        private val STEPS: Map<String, List<PipelineStep>> = linkedMapOf(
            "pre-render" to listOf(
                step("pre-render", "filtro_palabras", "T13", "word filter", available = true),
                step("pre-render", "biblia_estilo", "T14", "style bible", available = true),
                step("pre-render", "anticolision", "T15", "collision", available = false),
                step("pre-render", "boveda", "T21", "vault", available = false),
                step("pre-render", "series_plan", "T16", "series plan", available = false),
                step("pre-render", "pacing", "T39", "pacing pre-render", available = false),
            ),
            "daily" to listOf(
                step("daily", "calendario", "T23", "calendar", available = false),
                step("daily", "qa_audio", "T28", "audio QA", available = false),
                step("daily", "retencion", "T27", "retention", available = false),
                step("daily", "doctor", "T34", "reference doctor", available = true),
                step("daily", "render_gestor", "T29b", "render manager", available = false),
                step("daily", "tablero", "T22", "board", available = true),
                step("daily", "tanda_status", "", "package status", available = true),
            ),
            "weekly" to listOf(
                step("weekly", "radar_temas", "T11", "topic radar", available = false),
                step("weekly", "verifica_datos", "T12", "claim verification", available = false),
                step("weekly", "enrutador", "T33", "idea router", available = false),
                step("weekly", "optimizador", "T35", "publication optimizer", available = false),
                step("weekly", "dub_planner", "T36", "dub planner", available = false),
                step("weekly", "fatiga_formato", "T43", "format fatigue", available = false),
                step("weekly", "campanas", "T42", "campaigns", available = false),
                step("weekly", "fuentes_vivas", "T40", "live sources", available = false),
                step("weekly", "handles", "T41", "handles", available = false),
            ),
        )

        fun canonicalStages(stages: Collection<String>): List<String> {
            val expanded = mutableSetOf<String>()
            for (stage in stages) {
                when (stage) {
                    "all" -> expanded += STAGE_ORDER
                    in STAGE_ORDER -> expanded += stage
                    else -> throw IllegalArgumentException(
                        "Unknown pipeline stage: $stage (expected pre-render, daily, weekly, or all)",
                    )
                }
            }
            require(expanded.isNotEmpty()) { "No pipeline stages selected" }
            return STAGE_ORDER.filter { it in expanded }
        }

        fun countLegacyAccounts(payload: Path): Int {
            val cuentasPath = payload.resolve("cuentas.yml")
            if (!Files.isRegularFile(cuentasPath)) return 0
            val yaml = Yaml(configuration = YamlConfiguration(encodeDefaults = true, strictMode = false))
            return try {
                yaml.decodeFromString(LegacyCuentasIdsFile.serializer(), Files.readString(cuentasPath))
                    .cuentas.map { it.id }.toSet().size
            } catch (error: SerializationException) {
                0
            }
        }
    }
}

@Serializable
private data class LegacyCuentasIdsFile(
    val cuentas: List<LegacyCuentaIdFile> = emptyList(),
)

@Serializable
private data class LegacyCuentaIdFile(
    val id: String = "",
)
