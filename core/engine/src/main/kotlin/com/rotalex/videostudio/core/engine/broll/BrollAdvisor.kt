package com.rotalex.videostudio.core.engine.broll

import com.charleskorn.kaml.Yaml
import com.charleskorn.kaml.YamlConfiguration
import com.rotalex.videostudio.core.domain.Beat
import com.rotalex.videostudio.core.domain.BrollBeatRow
import com.rotalex.videostudio.core.domain.BrollReport
import com.rotalex.videostudio.core.domain.BrollShoppingGroup
import com.rotalex.videostudio.core.domain.BrollSuggestion
import com.rotalex.videostudio.core.domain.Script
import com.rotalex.videostudio.core.engine.script.normalizeLegacyText
import java.nio.file.Files
import java.nio.file.Path
import kotlin.math.round
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull

/**
 * One bank rule layer (role, style or account).
 */
data class BrollRule(
    val searchTerms: List<String> = emptyList(),
    val contextTerms: List<String> = emptyList(),
    val note: String = "",
    val avoid: List<String> = emptyList(),
)

/**
 * The deterministic b-roll bank (`broll/banco.yml`).
 */
data class BrollBank(
    val byRole: Map<String, BrollRule> = emptyMap(),
    val byStyle: Map<String, BrollRule> = emptyMap(),
    val byAccount: Map<String, BrollRule> = emptyMap(),
    val generic: List<String> = emptyList(),
)

/**
 * One script as the b-roll advisor consumes it.
 */
data class BrollScriptInput(
    val slug: String,
    val fileName: String,
    val script: Script,
)

/**
 * Deterministic b-roll advisor (legacy T19): beats without a defined
 * `broll_cue` get search-term suggestions from the bank (role →
 * style → account → generic). It never writes scripts — the operator
 * picks a clip and pastes the cue. Coverage is the share of defined
 * beats; durations prefer the manifest measure, else the plan.
 */
class BrollAdvisor(
    private val yaml: Yaml = Yaml(
        configuration = YamlConfiguration(encodeDefaults = true, strictMode = false),
    ),
) {
    /** Whether a beat cue counts as defined (non-empty and not a placeholder). */
    fun cueDefined(beat: Beat): Boolean {
        val value = beat.brollCue?.trim()?.lowercase() ?: ""
        return value.isNotEmpty() && value !in EMPTY_CUES
    }

    /**
     * The deterministic suggestion for one undefined beat: first role
     * rule whose normalized name prefixes the beat of role, up to two
     * search terms plus the style context term, generic fallback.
     */
    fun suggestionFor(
        beat: Beat,
        style: String,
        account: String,
        bank: BrollBank,
    ): BrollSuggestion {
        val role = normalizeLegacyText(beat.role)
        val matchedRule = bank.byRole.entries.firstOrNull { (name, _) ->
            role.startsWith(normalizeLegacyText(name))
        }
        val origin = if (matchedRule != null) "role:${matchedRule.key}" else "generic"
        val rule = matchedRule?.value
        val styleRule = bank.byStyle[style]
        val accountRule = bank.byAccount[account]

        val terms = mutableListOf<String>()
        terms += rule?.searchTerms.orEmpty().take(2)
        styleRule?.contextTerms?.firstOrNull()?.let { terms += it }
        val searchTerms = terms.ifEmpty { bank.generic }

        val note = listOfNotNull(
            rule?.note?.takeIf { it.isNotBlank() },
            styleRule?.note?.takeIf { it.isNotBlank() },
            accountRule?.note?.takeIf { it.isNotBlank() },
        ).joinToString(" ")
        return BrollSuggestion(
            origin = origin,
            searchTerms = searchTerms,
            note = note,
            avoid = accountRule?.avoid.orEmpty(),
        )
    }

    /**
     * Beat duration: the manifest measure when a package exists,
     * else the planned window, else null (a 0..0 window counts as
     * unplanned, since the script model cannot distinguish missing
     * times from zero).
     */
    fun durationOf(beat: Beat, manifestDurations: Map<String, Double>): Double? {
        manifestDurations[beat.id]?.let { return oneDecimal(it) }
        if (beat.tIn == 0.0 && beat.tOut == 0.0) return null
        return oneDecimal(beat.tOut - beat.tIn)
    }

    fun analyze(
        scripts: List<BrollScriptInput>,
        bank: BrollBank,
        manifestDurationsByFile: Map<String, Map<String, Double>>,
    ): BrollReport {
        val rows = mutableListOf<BrollBeatRow>()
        var defined = 0
        for (input in scripts) {
            val durations = manifestDurationsByFile[input.fileName] ?: emptyMap()
            for (beat in input.script.beats) {
                val isDefined = cueDefined(beat)
                if (isDefined) defined++
                rows += BrollBeatRow(
                    script = input.slug,
                    beat = beat.id.ifEmpty { "-" },
                    role = beat.role,
                    defined = isDefined,
                    currentCue = beat.brollCue ?: "",
                    durationS = durationOf(beat, durations),
                    suggestion = if (isDefined) {
                        null
                    } else {
                        suggestionFor(beat, input.script.style, input.script.account, bank)
                    },
                )
            }
        }
        val pending = rows.filter { !it.defined }
        val coverage = if (rows.isEmpty()) 100.0 else oneDecimal(100.0 * defined / rows.size)
        return BrollReport(
            totalBeats = rows.size,
            defined = defined,
            coveragePct = coverage,
            pending = pending,
            rows = rows,
            shoppingList = shoppingList(pending),
        )
    }

    /** Pending beats grouped by shared search terms, longest total first. */
    fun shoppingList(pending: List<BrollBeatRow>): List<BrollShoppingGroup> {
        val groups = LinkedHashMap<String, MutableList<BrollBeatRow>>()
        for (row in pending) {
            val key = row.suggestion?.searchTerms.orEmpty().joinToString("; ")
            groups.getOrPut(key) { mutableListOf() } += row
        }
        return groups.entries
            .map { (key, groupRows) ->
                BrollShoppingGroup(
                    searchTerms = key,
                    totalSeconds = groupRows.sumOf { it.durationS ?: 0.0 },
                    beats = groupRows.map { row ->
                        "${row.script}·${row.beat} (${row.durationS?.toString() ?: "?"}s)"
                    },
                )
            }
            .sortedWith(compareByDescending<BrollShoppingGroup> { it.totalSeconds }.thenBy { it.searchTerms })
    }

    /** Loads and parses the bank file of a payload. */
    fun readBank(payloadRoot: Path): BrollBank {
        val file = payloadRoot.resolve("fabrica-guiones").resolve("broll").resolve("banco.yml")
        require(Files.isRegularFile(file)) { "B-roll bank not found: $file" }
        return loadBankText(Files.readString(file))
    }

    fun loadBankText(text: String): BrollBank {
        val parsed = yaml.decodeFromString<LegacyBank>(text)
        fun rules(map: Map<String, LegacyRule>): Map<String, BrollRule> =
            map.mapValues { (_, rule) ->
                BrollRule(
                    searchTerms = rule.buscar ?: emptyList(),
                    contextTerms = rule.buscarContexto ?: emptyList(),
                    note = rule.nota ?: "",
                    avoid = rule.evitar ?: emptyList(),
                )
            }
        return BrollBank(
            byRole = rules(parsed.porRol),
            byStyle = rules(parsed.porEstilo),
            byAccount = rules(parsed.porCuenta),
            generic = parsed.generico?.buscar ?: emptyList(),
        )
    }

    /**
     * Manifest beat durations by script file name:
     * `guion file -> beat id -> duracion_s`.
     */
    fun manifestDurations(payloadRoot: Path): Map<String, Map<String, Double>> {
        val salidas = payloadRoot.resolve("fabrica-guiones").resolve("salidas")
        if (!Files.isDirectory(salidas)) return emptyMap()
        val manifests = Files.list(salidas).use { stream ->
            stream
                .filter { Files.isDirectory(it) }
                .sorted()
                .toList()
                .mapNotNull { dir ->
                    val file = dir.resolve("manifest.json")
                    if (Files.isRegularFile(file)) file else null
                }
        }
        val out = mutableMapOf<String, Map<String, Double>>()
        for (file in manifests) {
            val root = runCatching {
                Json.parseToJsonElement(Files.readString(file)) as? JsonObject
            }.getOrNull() ?: continue
            val scriptFile = ((root["guion"] as? JsonObject)?.get("file") as? JsonPrimitive)
                ?.contentOrNull?.takeIf { it.isNotBlank() } ?: continue
            val perBeat = ((root["audio"] as? JsonObject)?.get("per_beat") as? JsonObject)
                ?: continue
            out[scriptFile] = perBeat.mapValues { (_, value) ->
                (((value as? JsonObject)?.get("duracion_s") as? JsonPrimitive)
                    ?.doubleOrNull ?: 0.0)
            }
        }
        return out
    }

    @Serializable
    private data class LegacyBank(
        @SerialName("por_rol") val porRol: Map<String, LegacyRule> = emptyMap(),
        @SerialName("por_estilo") val porEstilo: Map<String, LegacyRule> = emptyMap(),
        @SerialName("por_cuenta") val porCuenta: Map<String, LegacyRule> = emptyMap(),
        val generico: LegacyGeneric? = null,
    )

    @Serializable
    private data class LegacyRule(
        val buscar: List<String>? = null,
        @SerialName("buscar_contexto") val buscarContexto: List<String>? = null,
        val nota: String? = null,
        val evitar: List<String>? = null,
    )

    @Serializable
    private data class LegacyGeneric(
        val buscar: List<String>? = null,
    )

    companion object {
        val EMPTY_CUES = setOf(
            "a definir", "a-definir", "a_definir", "pendiente", "tbd", "nada", "definir",
        )

        private fun oneDecimal(value: Double): Double = round(value * 10) / 10
    }
}
