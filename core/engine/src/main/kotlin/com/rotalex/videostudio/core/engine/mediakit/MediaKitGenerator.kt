package com.rotalex.videostudio.core.engine.mediakit

import com.rotalex.videostudio.core.domain.MediaKitFinding
import com.rotalex.videostudio.core.engine.identity.IdentityBibleInput
import com.rotalex.videostudio.core.engine.series.SeriesInput
import java.nio.file.Files
import java.nio.file.Path
import kotlin.math.round
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/**
 * One account page input of the media kit.
 */
data class MediaKitAccountInput(
    val id: String,
    val seed: String = "",
    val handleField: String? = null,
    val bio: String? = null,
    val offer: String? = null,
    val schedule: String = "",
    val hashtags: List<String> = emptyList(),
)

/**
 * Aggregated metrics of one account from `metricas.csv`.
 */
data class MediaKitMetrics(
    val videos: Int,
    val views: Long,
    val retProm: Double,
)

/**
 * Media kit generator (legacy T38): one deterministic A4 PDF page
 * per account regenerated from disk — bio block, color-pack chips,
 * bible tone, active series, metrics aggregates and publication
 * conditions. Accounts without a bio block fail `M1-sin-bio` and
 * produce no page.
 */
class MediaKitGenerator {

    /** Deterministic page render: same inputs, same bytes. */
    fun render(
        account: MediaKitAccountInput,
        bible: IdentityBibleInput,
        tokens: Map<String, String>,
        series: SeriesInput?,
        metrics: MediaKitMetrics?,
        generatedOn: String,
    ): ByteArray {
        val ops = mutableListOf<String>()
        var y = PAGE_HEIGHT - 118

        fun fill(r: Double, g: Double, b: Double) {
            ops += "${fmt(r)} ${fmt(g)} ${fmt(b)} rg"
        }
        fun text(x: Double, atY: Double, font: String, size: Double, value: String) {
            val escaped = SimplePdf.escapePdfString(value)
            ops += "BT /$font $size Tf 1 0 0 1 ${fmt(x)} ${fmt(atY)} Tm ($escaped) Tj ET"
        }
        fun heading(value: String) {
            fill(0.1, 0.1, 0.1)
            text(MARGIN, y, "F2", 12.0, value)
            y -= 16.0
        }

        val accent = parseHex(tokens["primary"] ?: DEFAULT_ACCENT)
        // Top band.
        fill(accent[0], accent[1], accent[2])
        ops += "0 ${fmt(PAGE_HEIGHT - 92)} $PAGE_WIDTH 92 re f"
        fill(1.0, 1.0, 1.0)
        val handle = account.handleField?.takeIf { it.isNotBlank() } ?: account.id
        text(MARGIN, PAGE_HEIGHT - 46, "F2", 22.0, "@$handle")
        text(
            MARGIN,
            PAGE_HEIGHT - 64,
            "F1",
            10.0,
            "TikTok · Instagram Reels · YouTube Shorts   ·   media kit $generatedOn",
        )
        text(MARGIN, PAGE_HEIGHT - 80, "F1", 9.0, bible.tone.take(110))

        // Bio + offer.
        heading("What this account is")
        fill(0.1, 0.1, 0.1)
        for (line in wrapText(account.bio ?: "", 100)) {
            text(MARGIN, y, "F1", 9.5, line)
            y -= 13.0
        }
        y -= 4.0
        fill(accent[0], accent[1], accent[2])
        text(MARGIN, y, "F1", 9.5, "Current offer: ${account.offer ?: ""}")
        y -= 24.0

        // Identity chips + treatment.
        heading("Visual identity and voice")
        if (tokens.isNotEmpty()) {
            val chips = listOf(
                "primary" to (tokens["primary"] ?: "#000000"),
                "surface" to (tokens["surface"] ?: "#000000"),
                "primary-container" to (tokens["primary-container"] ?: "#000000"),
            )
            for ((index, chip) in chips.withIndex()) {
                val (label, hex) = chip
                val rgb = parseHex(hex)
                fill(rgb[0], rgb[1], rgb[2])
                ops += "${fmt(MARGIN + index * 110.0)} ${fmt(y - 22)} 34 22 re f"
                fill(0.1, 0.1, 0.1)
                text(MARGIN + index * 110.0, y - 31, "F1", 6.5, hex.uppercase())
                text(MARGIN + index * 110.0, y - 40, "F1", 6.5, label)
            }
            y -= 52.0
        }
        fill(0.25, 0.25, 0.25)
        text(
            MARGIN,
            y,
            "F1",
            9.0,
            "Treatment: ${bible.treatment.ifEmpty { "-" }}  ·  anchor vocabulary: " +
                bible.preferredVocab.take(6).joinToString(", "),
        )
        y -= 24.0

        // Active series.
        fill(0.1, 0.1, 0.1)
        if (series != null) {
            heading("Active series: \"${series.name}\"")
            fill(0.1, 0.1, 0.1)
            for (line in wrapText(series.premise, 100)) {
                text(MARGIN, y, "F1", 9.0, line)
                y -= 13.0
            }
            y -= 2.0
            for (episode in series.episodes) {
                val state = if (!episode.slug.isNullOrBlank()) "published" else "in production"
                text(MARGIN + 14, y, "F1", 9.0, "EP${episode.n} — ${episode.topic} ($state)")
                y -= 12.0
            }
        } else {
            heading("Active series: (none declared)")
        }
        y -= 14.0

        // Metrics.
        heading("Performance")
        fill(0.1, 0.1, 0.1)
        if (metrics != null) {
            text(
                MARGIN,
                y,
                "F1",
                9.5,
                "${metrics.videos} published videos · ${formatThousands(metrics.views)} total views · " +
                    "average retention ${metrics.retProm}%",
            )
        } else {
            fill(0.45, 0.45, 0.45)
            text(
                MARGIN,
                y,
                "F1",
                9.5,
                "First publishing month under way — verifiable metrics available on request.",
            )
        }
        y -= 26.0

        // Publication conditions.
        heading("How we publish")
        fill(0.1, 0.1, 0.1)
        text(
            MARGIN,
            y,
            "F1",
            9.0,
            "Base time: ${account.schedule.ifEmpty { "-" }} ART · stagger +30/+60 per platform · " +
                "caption with ${account.hashtags.size} fixed account hashtags",
        )
        y -= 13.0
        text(
            MARGIN,
            y,
            "F1",
            9.0,
            "Format: vertical video 1080x1920 · 23-41 seconds · burned-in subtitles · per-platform covers",
        )
        y -= 13.0
        text(
            MARGIN,
            y,
            "F1",
            9.0,
            "Production: deterministic pipeline with per-piece QA (audio, script, identity) — " +
                "every video passes automatic gates before uploading",
        )

        return SimplePdf.build(
            title = "Media kit — ${account.id}",
            author = "video-studio",
            subject = "account media kit",
            creator = "video-studio mediakit (T38)",
            contentStream = ops.joinToString("\n"),
        )
    }

    /** Color-pack tokens of an account (`dark` scheme preferred, else `light`). */
    fun tokensOf(payloadRoot: Path, accountId: String): Map<String, String> {
        val file = payloadRoot.resolve("download").resolve("color-pack")
            .resolve(accountId).resolve("tokens.json")
        if (!Files.isRegularFile(file)) return emptyMap()
        val root = runCatching {
            Json.parseToJsonElement(Files.readString(file)) as? JsonObject
        }.getOrNull() ?: return emptyMap()
        val scheme = (root["dark"] as? JsonObject) ?: (root["light"] as? JsonObject)
            ?: return emptyMap()
        return scheme.entries.mapNotNull { (role, value) ->
            val hex = ((value as? JsonPrimitive)?.contentOrNull)?.takeIf { it.isNotBlank() }
            if (hex == null) null else role to hex
        }.toMap()
    }

    /** Slug → account map from the publish-kits on disk. */
    fun kitAccounts(payloadRoot: Path): Map<String, String> {
        val salidas = payloadRoot.resolve("fabrica-guiones").resolve("salidas")
        if (!Files.isDirectory(salidas)) return emptyMap()
        val kits = Files.list(salidas).use { stream ->
            stream
                .filter { Files.isDirectory(it) }
                .sorted()
                .toList()
                .mapNotNull { dir ->
                    val file = dir.resolve("publish").resolve("publish-kit.json")
                    if (Files.isRegularFile(file)) dir.fileName.toString() to file else null
                }
        }
        val out = mutableMapOf<String, String>()
        for ((folder, file) in kits) {
            val root = runCatching {
                Json.parseToJsonElement(Files.readString(file)) as? JsonObject
            }.getOrNull() ?: continue
            val slug = ((root["slug"]) as? JsonPrimitive)?.contentOrNull
                ?.takeIf { it.isNotBlank() } ?: folder
            out[slug] = ((root["cuenta"]) as? JsonPrimitive)?.contentOrNull ?: ""
        }
        return out
    }

    /** Metrics aggregates of one account from `metricas.csv`, or null without rows. */
    fun metricsOf(payloadRoot: Path, accountId: String, kitAccounts: Map<String, String>): MediaKitMetrics? {
        val csvFile = payloadRoot.resolve("fabrica-guiones").resolve("metricas").resolve("metricas.csv")
        if (!Files.isRegularFile(csvFile)) return null
        var videos = 0
        var views = 0L
        val retentions = mutableListOf<Double>()
        for (line in Files.readString(csvFile).lineSequence()) {
            if (line.startsWith("#")) continue
            val cells = line.split(",")
            if (cells.isEmpty() || cells[0].trim().lowercase() == "fecha") continue
            if (cells.size < 8) continue
            if (kitAccounts[cells[1].trim()] != accountId) continue
            val rowViews = cells[3].trim().toDoubleOrNull()?.toInt() ?: continue
            val retention = cells[7].trim().toDoubleOrNull() ?: continue
            videos++
            views += rowViews
            retentions += retention
        }
        if (videos == 0) return null
        return MediaKitMetrics(
            videos = videos,
            views = views,
            retProm = oneDecimal(retentions.average()),
        )
    }

    /** Greedy word wrap at [width] characters (long words hard-split). */
    fun wrapText(text: String, width: Int = 100): List<String> {
        if (text.isBlank()) return emptyList()
        val out = mutableListOf<String>()
        var current = ""
        for (word in text.split(WHITESPACE).filter { it.isNotEmpty() }) {
            var rest = word
            while (rest.length > width) {
                if (current.isNotEmpty()) {
                    out += current
                    current = ""
                }
                out += rest.take(width)
                rest = rest.drop(width)
            }
            if (current.isEmpty()) {
                current = rest
            } else if (current.length + 1 + rest.length <= width) {
                current = "$current $rest"
            } else {
                out += current
                current = rest
            }
        }
        if (current.isNotEmpty()) out += current
        return out
    }

    companion object {
        const val PAGE_WIDTH = 595.0
        const val PAGE_HEIGHT = 842.0
        const val MARGIN = 42.0
        const val DEFAULT_ACCENT = "#888888"

        private val WHITESPACE = Regex("\\s+")

        fun parseHex(hex: String): List<Double> {
            val clean = hex.removePrefix("#")
            if (clean.length < 6) return listOf(0.53, 0.53, 0.53)
            fun channel(start: Int): Double =
                (clean.substring(start, start + 2).toIntOrNull(16) ?: 0) / 255.0
            return listOf(channel(0), channel(2), channel(4))
        }

        private fun formatThousands(value: Long): String {
            // Legacy replaces ',' with '.' in the formatted number (es-AR style).
            return value.toString().reversed()
                .chunked(3).joinToString(",")
                .reversed().replace(",", ".")
        }

        private fun fmt(value: Double): String {
            val scaled = round(value * 100).toInt()
            val whole = scaled / 100
            val fraction = scaled % 100
            return if (fraction == 0) whole.toString()
            else if (fraction % 10 == 0) "$whole.${fraction / 10}"
            else "$whole.${fraction.toString().padStart(2, '0')}"
        }

        private fun oneDecimal(value: Double): Double = round(value * 10) / 10
    }
}

/** Legacy M1 finding for an account without a bio block. */
fun mediaKitMissingBio(accountId: String) = MediaKitFinding(
    severity = "FAIL",
    rule = "M1-sin-bio",
    detail = "$accountId: no bio_por_cuenta — complete cuentas.yml (T25)",
)
