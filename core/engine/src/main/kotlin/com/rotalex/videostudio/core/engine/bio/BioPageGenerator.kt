package com.rotalex.videostudio.core.engine.bio

import com.charleskorn.kaml.Yaml
import com.charleskorn.kaml.YamlConfiguration
import com.rotalex.videostudio.core.domain.BioEpisode
import com.rotalex.videostudio.core.domain.BioFinding
import com.rotalex.videostudio.core.engine.series.SeriesInput
import java.nio.file.Files
import java.nio.file.Path
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString

/**
 * The `bio_por_cuenta` block of one account. Null fields model a
 * missing block (`B1`) or missing entries (`B2`) exactly like the
 * legacy checks.
 */
data class BioBlockInput(
    val handle: String? = null,
    val bio: String? = null,
    val offer: String? = null,
)

/**
 * One account as the bio generator consumes it.
 */
data class BioAccountInput(
    val id: String,
    val seed: String = "",
    val block: BioBlockInput? = null,
)

/**
 * One cross-promotion link of the network.
 */
data class BioCrossLink(
    val name: String,
    val handle: String,
)

/**
 * Link-in-bio page generator (legacy T25): one self-contained HTML
 * page per account (zero JS, zero external assets) with the account
 * color seed, planned handle, bio offer, series episodes with
 * sha-current package marks and cross-links to the network. Page
 * frame text is English; operator data (handle, bio, offer, topics)
 * is interpolated verbatim (HTML-escaped).
 */
class BioPageGenerator(
    private val yaml: Yaml = Yaml(
        configuration = YamlConfiguration(encodeDefaults = true, strictMode = false),
    ),
) {
    /** Structural findings over the bio blocks (B1/B2). */
    fun bioFindings(accounts: List<BioAccountInput>): List<BioFinding> {
        val findings = mutableListOf<BioFinding>()
        for (account in accounts) {
            val block = account.block
            if (block == null) {
                findings += BioFinding(
                    "FAIL",
                    "B1-bio-block",
                    "${account.id}: no bio entry in cuentas.yml (bio_por_cuenta)",
                )
                continue
            }
            for (field in listOf("handle" to block.handle, "bio" to block.bio, "offer" to block.offer)) {
                if (field.second.isNullOrBlank()) {
                    findings += BioFinding(
                        "FAIL",
                        "B2-bio-campo",
                        "${account.id}: missing \"${field.first}\" in bio_por_cuenta",
                    )
                }
            }
        }
        return findings
    }

    /** Episodes of the account series file with package freshness resolved. */
    fun episodesOf(
        account: String,
        series: List<SeriesInput>,
        scriptShaBySlug: Map<String, String>,
        packageShas: Set<String>,
    ): List<BioEpisode> {
        val input = series.firstOrNull { it.file == "$account.yml" } ?: return emptyList()
        return input.episodes.map { episode ->
            val slug = episode.slug?.takeIf { it.isNotBlank() }
            val current = slug != null &&
                scriptShaBySlug[slug] != null &&
                scriptShaBySlug.getValue(slug) in packageShas
            BioEpisode(
                n = episode.n,
                topic = episode.topic,
                slug = slug,
                currentPackage = current,
            )
        }
    }

    /** Renders the full self-contained bio page of one account. */
    fun htmlFor(
        account: BioAccountInput,
        block: BioBlockInput,
        episodes: List<BioEpisode>,
        others: List<BioCrossLink>,
    ): String {
        val accent = account.seed.ifBlank { "#333333" }
        val handle = block.handle ?: ""
        val initial = account.id.firstOrNull()?.uppercase() ?: ""
        val episodeLines = episodes.joinToString("") { episode ->
            val mark = when {
                episode.currentPackage -> " · package ready"
                episode.slug != null -> " · in production"
                else -> ""
            }
            "<div class=\"ep\"><b>EP${episode.n}.</b> ${escape(episode.topic)}$mark</div>"
        }
        val crossLines = others.joinToString("") { other ->
            "<a class=\"link\" href=\"https://www.tiktok.com/@${escape(other.handle)}\" " +
                "target=\"_blank\" rel=\"noopener\">${escape(other.name)} " +
                "<span>@${escape(other.handle)}</span></a>"
        }
        val platformLines = PLATFORMS.joinToString("\n") { (name, urlTemplate) ->
            val url = urlTemplate.replace("{}", escape(handle))
            "<a class=\"link\" href=\"$url\" target=\"_blank\" rel=\"noopener\">" +
                "$name <span>@${escape(handle)}</span></a>"
        }
        val css = CSS.replace("{acc}", accent)
        return """
            <!DOCTYPE html>
            <html lang="en">
            <head>
            <meta charset="utf-8">
            <meta name="viewport" content="width=device-width, initial-scale=1">
            <title>@${escape(handle)}</title>
            <style>$css</style>
            </head>
            <body>
            <div class="page">
              <div class="head">
                <div class="avatar">${escape(initial)}</div>
                <div class="handle">@${escape(handle)}</div>
                <div class="red">${escape(account.id)}</div>
                <p class="bio">${escape(block.bio ?: "")}</p>
              </div>

              <a class="oferta" href="https://www.tiktok.com/@${escape(handle)}" target="_blank" rel="noopener">${escape(block.offer ?: "")}</a>
              <div class="nota">planned handle: register it and regenerate if it changes</div>

              <div class="seccion">The series</div>
              ${episodeLines.ifEmpty { "<div class=\"ep\">(series to define)</div>" }}

              <div class="seccion">Platforms</div>
              $platformLines

              <div class="seccion">Other network accounts</div>
              ${crossLines.ifEmpty { "<div class=\"ep\">(single-account matrix)</div>" }}

              <footer>link-in-bio generated by video-studio bio (T25) · ${escape(account.id)}</footer>
            </div>
            </body>
            </html>
        """.trimIndent() + "\n"
    }

    /**
     * Reads the full bio blocks from the legacy `cuentas.yml`.
     * Null when the legacy file does not exist.
     */
    fun readLegacyBios(payloadRoot: Path): Map<String, BioBlockInput>? {
        val file = payloadRoot.resolve("fabrica-guiones").resolve("cuentas.yml")
        if (!Files.isRegularFile(file)) return null
        val parsed = yaml.decodeFromString<LegacyCuentasBios>(Files.readString(file))
        return parsed.bios.mapValues { (_, bio) ->
            BioBlockInput(handle = bio.handle, bio = bio.bio, offer = bio.oferta)
        }
    }

    @Serializable
    private data class LegacyCuentasBios(
        @SerialName("bio_por_cuenta") val bios: Map<String, LegacyBioBlock> = emptyMap(),
    )

    @Serializable
    private data class LegacyBioBlock(
        val handle: String? = null,
        val bio: String? = null,
        val oferta: String? = null,
    )

    companion object {
        val PLATFORMS = listOf(
            "TikTok" to "https://www.tiktok.com/@{}",
            "Instagram" to "https://www.instagram.com/{}",
            "YouTube" to "https://www.youtube.com/@{}",
        )

        private fun escape(text: String): String = text
            .replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")
            .replace("'", "&#39;")

        private val CSS = """
            :root { --acc: {acc}; --bg: #FAF8FF; --ink: #1B1B21; --card: #FFFFFF; }
            * { margin: 0; padding: 0; box-sizing: border-box; }
            body { background: var(--bg); color: var(--ink);
                   font-family: system-ui, -apple-system, 'Segoe UI', Roboto, sans-serif;
                   display: flex; justify-content: center; min-height: 100vh; }
            .page { width: 100%; max-width: 420px; padding: 32px 20px 48px; }
            .head { text-align: center; margin-bottom: 24px; }
            .avatar { width: 84px; height: 84px; border-radius: 50%;
                      background: var(--acc); color: #fff; font-size: 34px; font-weight: 700;
                      display: flex; align-items: center; justify-content: center;
                      margin: 0 auto 14px; letter-spacing: 1px; }
            .handle { font-size: 20px; font-weight: 700; }
            .red { color: var(--acc); font-weight: 600; font-size: 13px; margin-top: 2px; }
            .bio { font-size: 14px; line-height: 1.5; color: #444; margin-top: 10px; }
            .oferta { display: block; background: var(--acc); color: #fff; text-align: center;
                      font-weight: 700; font-size: 15px; text-decoration: none;
                      border-radius: 999px; padding: 14px 18px; margin: 18px 0 8px; }
            .oferta:hover { filter: brightness(0.94); }
            .nota { font-size: 11px; color: #888; text-align: center; margin-bottom: 18px; }
            .seccion { font-size: 12px; font-weight: 700; text-transform: uppercase;
                       letter-spacing: 1.2px; color: #888; margin: 22px 0 10px; }
            .link { display: flex; justify-content: space-between; align-items: center;
                    background: var(--card); border: 1px solid #E4E1EE; border-radius: 14px;
                    padding: 13px 16px; margin-bottom: 8px; text-decoration: none; color: var(--ink);
                    font-size: 14px; font-weight: 600; }
            .link span { color: #999; font-size: 12px; font-weight: 400; }
            .link:hover { border-color: var(--acc); }
            .ep { font-size: 13px; color: #555; margin-bottom: 6px;
                  padding-left: 12px; border-left: 3px solid var(--acc); }
            .ep b { color: var(--ink); }
            footer { margin-top: 28px; text-align: center; font-size: 11px; color: #AAA; }
        """.trimIndent()
    }
}
