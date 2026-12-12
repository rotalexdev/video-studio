package com.rotalex.videostudio.core.engine.vault

import com.charleskorn.kaml.Yaml
import com.charleskorn.kaml.YamlConfiguration
import com.charleskorn.kaml.YamlList
import com.charleskorn.kaml.YamlMap
import com.charleskorn.kaml.YamlNull
import com.charleskorn.kaml.YamlScalar
import com.rotalex.videostudio.core.domain.Script
import com.rotalex.videostudio.core.domain.VaultFinding
import com.rotalex.videostudio.core.domain.VaultItem
import com.rotalex.videostudio.core.domain.VaultSource
import com.rotalex.videostudio.core.engine.script.normalizeLegacyText

/**
 * One official script as the vault consumes it.
 */
data class VaultScriptInput(
    val slug: String,
    val account: String,
    val script: Script,
)

/**
 * One validated manual vault entry (`manual.yml`).
 */
data class ManualVaultEntry(
    val account: String,
    val type: String,
    val text: String,
    val originSlug: String = "manual",
    val allowReuse: Boolean = false,
)

/**
 * Validated-material vault (legacy T21): answers "did I already use
 * this hook / CTA / number?" before producing. Pieces are extracted
 * automatically from official scripts (hook = first beat, CTA = CTA
 * beat, claims = numeric voice fragments) plus manual operator
 * entries. Reuse state is derived from the sources on disk.
 */
class VaultBuilder(
    private val yaml: Yaml = Yaml(
        configuration = YamlConfiguration(encodeDefaults = true, strictMode = false),
    ),
) {
    /**
     * Builds the vault items from official scripts and the manual
     * catalogue text (null = auto-only vault, a valid state).
     * Returns items in stable (account, type, normalized text) order
     * plus structural manual findings (B1/B2).
     */
    fun build(
        scripts: List<VaultScriptInput>,
        manualText: String?,
    ): Pair<List<VaultItem>, List<VaultFinding>> {
        val items = LinkedHashMap<Triple<String, String, String>, VaultItem>()
        fun add(account: String, type: String, text: String, slug: String, origin: String) {
            if (text.isBlank()) return
            val key = Triple(account, type, normalizeLegacyText(text))
            val existing = items[key]
            val source = VaultSource(slug = slug, origin = origin)
            items[key] = if (existing == null) {
                VaultItem(
                    account = account,
                    type = type,
                    text = text.trim(),
                    sources = listOf(source),
                )
            } else {
                existing.copy(sources = existing.sources + source)
            }
        }

        for (input in scripts) {
            val account = input.account.ifEmpty { "-" }
            for ((type, text) in piecesOf(input.script)) {
                add(account, type, text, input.slug, "auto")
            }
        }

        val (manualEntries, findings) = parseManual(manualText)
        for (entry in manualEntries) {
            add(entry.account, entry.type, entry.text, entry.originSlug, "manual")
            if (entry.allowReuse) {
                val key = Triple(entry.account, entry.type, normalizeLegacyText(entry.text))
                items[key]?.let { items[key] = it.copy(allowReuse = true) }
            }
        }

        val sorted = items.values.sortedWith(
            compareBy<VaultItem> { it.account }
                .thenBy { it.type }
                .thenBy { normalizeLegacyText(it.text) },
        )
        return sorted to findings
    }

    /** The comparable pieces of a script: hook, CTA and numeric claims. */
    fun piecesOf(script: Script): List<Pair<String, String>> {
        val out = mutableListOf<Pair<String, String>>()
        hookBeat(script)?.let { beat ->
            if (beat.voice.isNotBlank()) out += "hook" to beat.voice
            if (!beat.onText.isNullOrBlank()) out += "hook" to beat.onText
        }
        ctaBeat(script)?.let { beat ->
            if (beat.voice.isNotBlank()) out += "cta" to beat.voice
            if (!beat.onText.isNullOrBlank()) out += "cta" to beat.onText
        }
        for (claim in claimsOf(script)) {
            out += "frase" to claim
        }
        return out
    }

    private fun hookBeat(script: Script) =
        script.beats.firstOrNull()?.takeIf { it.voice.isNotBlank() || !it.onText.isNullOrBlank() }

    private fun ctaBeat(script: Script) =
        script.beats.lastOrNull { beat ->
            beat.role.lowercase() == "cta" || beat.id == "cta"
        }?.takeIf { it.voice.isNotBlank() || !it.onText.isNullOrBlank() }

    /** Numeric voice fragments of a script, stable-deduplicated by normalized text. */
    fun claimsOf(script: Script): List<String> {
        val out = mutableListOf<String>()
        val seen = mutableSetOf<String>()
        for (beat in script.beats) {
            val voice = beat.voice
            if (voice.none { it.isDigit() } && '%' !in voice) continue
            for (sentence in voice.replace('?', '.').split(".")) {
                val trimmed = sentence.trim()
                if (trimmed.isEmpty()) continue
                if (trimmed.none { it.isDigit() } && '%' !in trimmed) continue
                val key = normalizeLegacyText(trimmed)
                if (key.isNotEmpty() && seen.add(key)) out += trimmed
            }
        }
        return out
    }

    /**
     * Parses the manual vault catalogue. Structural problems fail
     * `B1-*`/`B2-*` exactly like the legacy tool; incomplete entries
     * are reported and skipped (the legacy crashes on them later —
     * deliberate hardening deviation).
     */
    fun parseManual(text: String?): Pair<List<ManualVaultEntry>, List<VaultFinding>> {
        if (text == null) return emptyList<ManualVaultEntry>() to emptyList()
        val node = try {
            yaml.parseToYamlNode(text)
        } catch (error: Exception) {
            return emptyList<ManualVaultEntry>() to listOf(
                VaultFinding("FAIL", "B1-manual-parse", "manual.yml: ${error.message}"),
            )
        }
        if (node !is YamlList) {
            return emptyList<ManualVaultEntry>() to listOf(
                VaultFinding("FAIL", "B1-manual-lista", "manual.yml must be a LIST of entries"),
            )
        }
        val entries = mutableListOf<ManualVaultEntry>()
        val findings = mutableListOf<VaultFinding>()
        for ((index, element) in node.items.withIndex()) {
            if (element !is YamlMap) {
                findings += VaultFinding(
                    "FAIL", "B2-entrada", "manual.yml[$index]: not a mapping",
                )
                continue
            }
            val fields = element.scalarFields()
            var complete = true
            for (field in listOf("cuenta", "tipo", "texto")) {
                if (fields[field].isNullOrBlank()) {
                    findings += VaultFinding(
                        "FAIL", "B2-entrada", "manual.yml[$index]: missing \"$field\"",
                    )
                    complete = false
                }
            }
            val type = fields["tipo"] ?: ""
            if (type !in TYPES) {
                findings += VaultFinding(
                    "FAIL",
                    "B2-entrada",
                    "manual.yml[$index]: type '$type' is not in ${TYPES.sorted()}",
                )
                complete = false
            }
            if (!complete) continue
            entries += ManualVaultEntry(
                account = fields.getValue("cuenta"),
                type = type,
                text = fields.getValue("texto"),
                originSlug = fields["slug_origen"]?.takeIf { it.isNotBlank() } ?: "manual",
                allowReuse = fields["permitir_reuso"] == "true",
            )
        }
        return entries to findings
    }

    private fun YamlMap.scalarFields(): Map<String, String> {
        val out = mutableMapOf<String, String>()
        for ((keyNode, valueNode) in entries) {
            val key = (keyNode as? YamlScalar)?.content ?: continue
            out[key] = when (valueNode) {
                is YamlScalar -> valueNode.content
                YamlNull -> ""
                else -> ""
            }
        }
        return out
    }

    /** Usage state of a piece from its automatic sources. */
    fun usageState(item: VaultItem): Pair<String, List<String>> {
        val slugs = item.sources
            .filter { it.origin == "auto" }
            .map { it.slug }
            .distinct()
            .sorted()
        return when {
            slugs.size > 1 -> "REUSED" to slugs
            slugs.isNotEmpty() -> "in-use" to slugs
            else -> "manual-only" to emptyList()
        }
    }

    /**
     * The plan report lines plus findings (manual errors carried in,
     * `B4-reutilizado` avisos added), sections per supplied account.
     */
    fun plan(
        accounts: List<String>,
        items: List<VaultItem>,
        manualFindings: List<VaultFinding>,
        scriptCount: Int,
    ): Pair<List<String>, List<VaultFinding>> {
        val findings = manualFindings.toMutableList()
        val lines = mutableListOf<String>()
        lines += "# Validated material vault (T21)"
        lines += ""
        lines += "Total pieces: **${items.size}** (auto + manual). " +
            "Auto from $scriptCount official scripts."
        lines += ""
        for (accountId in accounts) {
            val own = items.filter { it.account == accountId }
            if (own.isEmpty()) {
                lines += "## $accountId"
                lines += ""
                lines += "(no pieces)"
                lines += ""
                continue
            }
            lines += "## $accountId (${own.size} pieces)"
            lines += ""
            for (item in own) {
                val (state, slugs) = usageState(item)
                val tag = when (state) {
                    "REUSED" -> "!"
                    "in-use" -> "·"
                    else -> "+"
                }
                val text = item.text.replace("\n", " ")
                val sourcesSuffix = if (slugs.isNotEmpty()) {
                    "  <- ${slugs.joinToString(", ")}"
                } else {
                    ""
                }
                val reuseSuffix = if (item.allowReuse) "  (reuse allowed)" else ""
                lines += "- [$state] `${item.type}` $tag \"${text.take(90)}\"$sourcesSuffix$reuseSuffix"
                if (state == "REUSED" && !item.allowReuse) {
                    findings += VaultFinding(
                        "AVISO",
                        "B4-reutilizado",
                        "$accountId ${item.type}: \"${text.take(60)}\" already used by " +
                            "${slugs.joinToString(", ")} — decide whether it is intentional reuse " +
                            "(manual.yml allowReuse)",
                    )
                }
            }
            lines += ""
        }
        return lines to findings
    }

    /**
     * Checks a new script's pieces against the vault: exact reuse
     * without permission fails `B3-reuso-exacto`; similarity ≥ 0.8
     * (difflib ratio over normalized text) warns `B6-reuso-similar`.
     */
    fun checkNew(
        items: List<VaultItem>,
        script: Script,
    ): Pair<List<String>, List<VaultFinding>> {
        val account = script.account.ifEmpty { "-" }
        val lines = mutableListOf<String>()
        val findings = mutableListOf<VaultFinding>()
        val pieces = piecesOf(script)
        if (pieces.isEmpty()) {
            lines += "(no comparable pieces: no hook/cta/claims)"
            return lines to findings
        }
        for ((type, text) in pieces) {
            val hits = items
                .filter { it.type == type && it.account == account }
                .map { item ->
                    Triple(
                        item,
                        DifflibRatio.ratio(
                            normalizeLegacyText(text),
                            normalizeLegacyText(item.text),
                        ),
                        normalizeLegacyText(text) == normalizeLegacyText(item.text),
                    )
                }
                .filter { (_, score, exact) -> exact || score >= SIMILARITY_THRESHOLD }
                .sortedByDescending { it.second }
            if (hits.isEmpty()) {
                lines += "- `$type` \"${text.take(70)}\" -> free"
                continue
            }
            for ((item, score, exact) in hits) {
                val origin = item.sources.joinToString(", ") { it.slug }
                if (exact && !item.allowReuse) {
                    lines += "- `$type` \"${text.take(70)}\" -> **EXACT** already in vault ($origin)"
                    findings += VaultFinding(
                        "FAIL",
                        "B3-reuso-exacto",
                        "$account $type: EXACT piece from $origin " +
                            "(\"allowReuse: true\" in manual.yml if intentional)",
                    )
                } else {
                    val scoreText = format2(score)
                    lines += "- `$type` \"${text.take(70)}\" -> similar $scoreText with $origin"
                    findings += VaultFinding(
                        "AVISO",
                        "B6-reuso-similar",
                        "$account $type: $scoreText with piece from $origin",
                    )
                }
            }
        }
        return lines to findings
    }

    private fun format2(value: Double): String {
        val scaled = kotlin.math.round(value * 100).toInt()
        return "${scaled / 100}.${(scaled % 100).toString().padStart(2, '0')}"
    }

    companion object {
        const val SIMILARITY_THRESHOLD = 0.8
        val TYPES = setOf("hook", "cta", "frase")
    }
}
