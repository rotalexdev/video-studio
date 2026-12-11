package com.rotalex.videostudio.core.engine.playbook

import com.charleskorn.kaml.Yaml
import com.charleskorn.kaml.YamlConfiguration
import com.rotalex.videostudio.core.domain.PlaybookFinding
import com.rotalex.videostudio.core.engine.identity.IdentityChecker
import com.rotalex.videostudio.core.engine.series.SeriesInput
import java.nio.file.Files
import java.nio.file.Path
import kotlinx.serialization.decodeFromString

/**
 * One account as the playbook generator consumes it.
 */
data class PlaybookAccountInput(
    val id: String,
    val personality: String = "",
)

/**
 * Comment playbook generator (legacy T24): one markdown playbook per
 * account with bible tone, suggested pinned comment (series + next
 * episode), response window, six per-type templates in the account
 * voice and the golden rules.
 *
 * Templates are data, never code: the bundled legacy voices ship as
 * the `playbooks/templates.yml` resource and a payload may override
 * them at `fabrica-guiones/playbooks/templates.yml`. Accounts without
 * curated templates get the legacy undefined-template line.
 */
class PlaybookGenerator(
    private val yaml: Yaml = Yaml(
        configuration = YamlConfiguration(encodeDefaults = true, strictMode = false),
    ),
    private val identityChecker: IdentityChecker = IdentityChecker(yaml),
) {
    /**
     * The next-episode pointer of an account series: the first episode
     * without a script slug, else the last episode number, else the
     * undefined placeholder — exactly the legacy derivation.
     */
    fun nextEpisode(series: List<SeriesInput>, accountId: String): Pair<String, String> {
        val input = series.firstOrNull { it.file == "$accountId.yml" }
            ?: return "(series to define)" to "next episode (to define)"
        val next = input.episodes.firstOrNull { it.slug.isNullOrBlank() }
        val text = when {
            next != null -> "EP${next.n}: ${next.topic}"
            input.episodes.isNotEmpty() -> "EP${input.episodes.last().n}"
            else -> "next episode (to define)"
        }
        return input.name to text
    }

    /**
     * Bible tone and treatment of an account: from its legacy bible
     * when present, else the account personality with the legacy
     * default treatment.
     */
    fun toneOf(payloadRoot: Path, account: PlaybookAccountInput): Pair<String, String> {
        val bible = identityChecker.readLegacyBible(payloadRoot, account.id)
        return if (bible != null) {
            bible.tone to bible.treatment.ifEmpty { "voseo" }
        } else {
            account.personality to "voseo"
        }
    }

    /**
     * Renders one account playbook. [templatesText] is the curated
     * template body per type, or null for the undefined fallback.
     */
    fun generate(
        account: PlaybookAccountInput,
        tone: String,
        treatment: String,
        seriesName: String,
        nextEpisodeText: String,
        templatesText: Map<String, String>?,
    ): String {
        val lines = mutableListOf<String>()
        lines += "# Comment playbook -- ${account.id} (T24)"
        lines += ""
        lines += "Personality: ${account.personality}  ·  Treatment: $treatment  ·  Bible tone: $tone"
        lines += ""
        lines += "## Suggested pinned comment"
        lines += ""
        lines += "- Post on every video: *\"Series \\\"$seriesName\\\" -- next episode: $nextEpisodeText. " +
            "Do not forget to save this video to apply it.\"*"
        lines += "- If the video itself is the next EP: pin the comment with the CTA conversation question " +
            "(every script carries one)."
        lines += ""
        lines += "## Response window"
        lines += ""
        lines += "- First 60 min: answer EVERYTHING that appears (early interaction pushes the video reach)."
        lines += "- 24 h: second pass. After that, only questions and data."
        lines += ""
        lines += "## Templates by type (adapt, do not paste in bulk)"
        lines += ""
        for (type in TYPES) {
            val text = templatesText?.get(type)?.takeIf { it.isNotBlank() }
                ?: "(template not defined)"
            lines += "- **$type**: $text"
        }
        lines += ""
        lines += "## Golden rules"
        lines += ""
        for (rule in GOLDEN_RULES) {
            lines += "- $rule"
        }
        lines += ""
        lines += "## Metrics hook"
        lines += ""
        lines += "When loading the video row into metricas.csv, record the `comentarios` " +
            "column; if a video beats the account average, review WHAT comment sparked " +
            "the conversation and save it to boveda/manual.yml (T21) when reusable."
        lines += ""
        return lines.joinToString("\n")
    }

    /**
     * Gate findings over the written playbooks: `P1-sin-playbook` for a
     * missing/empty sheet, `P2-plantillas` when fewer than the six
     * type markers are present.
     */
    fun gate(accounts: List<PlaybookAccountInput>, playbooksDir: Path): List<PlaybookFinding> {
        val findings = mutableListOf<PlaybookFinding>()
        for (account in accounts) {
            val file = playbooksDir.resolve("${account.id}.md")
            if (!Files.isRegularFile(file) || Files.readString(file).isBlank()) {
                findings += PlaybookFinding(
                    severity = "FAIL",
                    rule = "P1-sin-playbook",
                    detail = "missing playbooks/${account.id}.md (generate with --escribir)",
                )
                continue
            }
            val text = Files.readString(file)
            val present = TYPES.count { type -> "**$type**" in text }
            if (present < TYPES.size) {
                findings += PlaybookFinding(
                    severity = "FAIL",
                    rule = "P2-plantillas",
                    detail = "${account.id}: $present/${TYPES.size} templates",
                )
            }
        }
        return findings
    }

    /** Output directory of the written playbooks inside a payload. */
    fun playbooksDir(payloadRoot: Path): Path =
        payloadRoot.resolve("fabrica-guiones").resolve("playbooks")

    /**
     * Loads the template catalogue: the payload override
     * (`fabrica-guiones/playbooks/templates.yml`) when present, else
     * the bundled legacy voices resource.
     */
    fun loadTemplates(payloadRoot: Path): Map<String, Map<String, String>> {
        val override = playbooksDir(payloadRoot).resolve("templates.yml")
        val text = if (Files.isRegularFile(override)) {
            Files.readString(override)
        } else {
            javaClass.getResourceAsStream(BUNDLED_RESOURCE)?.bufferedReader()
                ?.use { it.readText() }
                ?: error("Bundled playbook templates not found: $BUNDLED_RESOURCE")
        }
        return loadTemplatesText(text)
    }

    fun loadTemplatesText(text: String): Map<String, Map<String, String>> {
        val parsed: Map<String, Map<String, String>> =
            yaml.decodeFromString(text)
        return parsed.mapValues { (_, templates) ->
            templates.mapValues { (_, body) -> body.trim() }
        }
    }

    companion object {
        const val BUNDLED_RESOURCE = "/playbooks/templates.yml"

        val TYPES = listOf(
            "pregunta", "critica", "elogio", "pedido_mas", "dato_dudoso", "troll_spam",
        )

        val GOLDEN_RULES = listOf(
            "Response window: the first 60 minutes are the highest-impact zone " +
                "(the algorithm measures early interaction); after that, everything " +
                "left is answered within 24 h.",
            "Answer questions BEFORE praise: a useful reply generates new replies (comment chains).",
            "Never promise results (money, body, guaranteed discipline): the matrix teaches structure, not outcomes.",
            "Never debate politics, religion or other accounts: cut it with 'we stay on the video idea'.",
            "Delete: links, spam, selling anything, insults to other commenters. " +
                "Answer: content criticism, doubts, data-backed challenges.",
            "Pinned comment: ALWAYS points to the next series episode (turns viewer into follower).",
            "Zero emojis in replies: the matrix writes in the same voice as the scripts (bible T14).",
            "Record the video comments in metricas.csv (T9): the column already exists.",
        )
    }
}
