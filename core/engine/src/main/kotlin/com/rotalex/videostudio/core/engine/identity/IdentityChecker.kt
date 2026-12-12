package com.rotalex.videostudio.core.engine.identity

import com.charleskorn.kaml.Yaml
import com.charleskorn.kaml.YamlConfiguration
import com.rotalex.videostudio.core.domain.IdentityFinding
import com.rotalex.videostudio.core.domain.VoiceProfile
import com.rotalex.videostudio.core.engine.manifest.ManifestIndex
import java.nio.file.Files
import java.nio.file.Path
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/**
 * One stacking entry of an account recipe (legacy `apilar`).
 */
data class IdentityStackingInput(
    val on: String = "",
    val card: String = "",
    val paramsText: String = "",
)

/**
 * One account as identity consumes it, from the legacy `cuentas.yml`
 * or the canonical store.
 */
data class IdentityAccountInput(
    val id: String,
    val seed: String = "",
    val variant: String = "",
    val voiceId: String = "",
    val personality: String = "",
    val bandStyle: String? = null,
    val retimingGapS: Double? = null,
    val retimingHookPlusS: Double? = null,
    val retimingCtaPlusS: Double? = null,
    val stacking: List<IdentityStackingInput> = emptyList(),
    val schedule: String = "",
    val captionTone: String = "",
    val hashtags: List<String> = emptyList(),
)

/**
 * The style bible essentials an identity sheet prints.
 */
data class IdentityBibleInput(
    val tone: String = "",
    val treatment: String = "",
    val maxWords: Int? = null,
    val averageMax: Int? = null,
    val avoidedVocab: List<String> = emptyList(),
    val preferredVocab: List<String> = emptyList(),
)

/**
 * One package as the identity check consumes it, with poster files
 * already resolved against disk by the caller.
 */
data class IdentityPackageInput(
    val slug: String,
    val account: String = "",
    val voiceId: String? = null,
    val missingPosters: List<String> = emptyList(),
)

/**
 * Visual identity consolidation and consistency (legacy T17):
 * one canonical sheet page per account, and checks C1–C5 over the
 * real matrix — registered accounts, package voice matching the
 * account voice, manifest posters on disk, color-pack presence and
 * a unique band style per account.
 */
class IdentityChecker(
    private val yaml: Yaml = Yaml(
        configuration = YamlConfiguration(encodeDefaults = true, strictMode = false),
    ),
) {
    fun check(
        accounts: List<IdentityAccountInput>,
        scriptAccounts: List<Pair<String, String>>,
        packages: List<IdentityPackageInput>,
        colorPackExistsByAccount: Map<String, Boolean>,
    ): List<IdentityFinding> {
        val findings = mutableListOf<IdentityFinding>()
        fun finding(account: String, severity: String, rule: String, detail: String) {
            findings += IdentityFinding(
                account = account.ifEmpty { "-" },
                severity = severity,
                rule = rule,
                detail = detail,
            )
        }

        val registered = accounts.map { it.id }.toSet()
        val accountById = accounts.associateBy { it.id }

        // C5: unique band per account (shared sonic footprint).
        val byBand = LinkedHashMap<String?, MutableList<String>>()
        for (account in accounts) {
            byBand.getOrPut(account.bandStyle) { mutableListOf() } += account.id
        }
        for ((band, ids) in byBand) {
            if (ids.size > 1) {
                finding(
                    ids.first(),
                    "AVISO",
                    "C5-banda-unica",
                    "${ids.joinToString(", ")} share band '$band' — shared sonic footprint",
                )
            }
        }

        // C4: color-pack exists per account.
        for (account in accounts) {
            if (colorPackExistsByAccount[account.id] != true) {
                finding(account.id, "AVISO", "C4-color-pack", "no download/color-pack/tokens.json")
            }
        }

        // C1: scripts with a registered account.
        for ((slug, account) in scriptAccounts) {
            if (account !in registered) {
                finding(
                    "",
                    "FAIL",
                    "C1-cuenta-registrada",
                    "$slug: account '$account' is not in cuentas.yml",
                )
            }
        }

        // C1/C2/C3: packages.
        for (pkg in packages) {
            if (pkg.account !in registered) {
                finding(
                    "",
                    "FAIL",
                    "C1-cuenta-registrada",
                    "salidas/${pkg.slug}: account '${pkg.account}' not registered",
                )
                continue
            }
            val expectedVoice = accountById.getValue(pkg.account).voiceId
            if (pkg.voiceId != expectedVoice) {
                finding(
                    pkg.account,
                    "FAIL",
                    "C2-voz-cuenta",
                    "salidas/${pkg.slug}: vozId=${pkg.voiceId} != $expectedVoice",
                )
            }
            for (poster in pkg.missingPosters) {
                finding(
                    pkg.account,
                    "FAIL",
                    "C3-poster-existe",
                    "salidas/${pkg.slug}: missing $poster",
                )
            }
        }

        return findings
    }

    /**
     * Renders the canonical identity sheet of one account (legacy
     * `--hojas` page), with graceful empty sections.
     */
    fun sheet(
        account: IdentityAccountInput,
        voice: VoiceProfile?,
        bible: IdentityBibleInput?,
        palette: List<Pair<String, String>>,
        scriptSlugs: List<String>,
        packageSlugs: List<String>,
    ): String {
        val lines = mutableListOf<String>()
        lines += "# Identity — ${account.id}"
        lines += ""
        lines += "- seed: `${account.seed}` · M3 variant: `${account.variant}`"
        lines += "- personality: ${account.personality}"
        lines += ""
        lines += "## Palette (M3 color-pack, light scheme)"
        if (palette.isNotEmpty()) {
            for ((role, hex) in palette) {
                lines += "- $role: `$hex`"
            }
        } else {
            lines += "- no generated color-pack (see in --check)"
        }
        lines += ""
        lines += "## Voice (voces.yml — authoritative table)"
        if (voice != null) {
            lines += "- alias: `${account.voiceId}` -> zai `${voice.voiceId}` @ speed ${voice.speed}"
            lines += "- planning wpm: ${voice.wpmEst} · label: ${voice.label}"
        }
        lines += ""
        lines += "## Studio recipe (T4) + band (T7)"
        if (account.retimingGapS != null || account.retimingHookPlusS != null || account.retimingCtaPlusS != null) {
            lines += "- retiming: gap ${account.retimingGapS}s · hook+ ${account.retimingHookPlusS}s · " +
                "cta+ ${account.retimingCtaPlusS}s"
        }
        for (stacking in account.stacking) {
            val params = stacking.paramsText.takeIf { it.isNotBlank() }?.let { " $it" } ?: ""
            lines += "- stack `${stacking.on}` -> ${stacking.card}$params"
        }
        if (account.bandStyle != null) {
            lines += "- band: ${account.bandStyle}"
        }
        lines += ""
        lines += "## Style (bible T14)"
        if (bible != null) {
            lines += "- tone: ${bible.tone}"
            lines += "- treatment: ${bible.treatment} · max ${bible.maxWords} words/sentence (avg ≤ ${bible.averageMax})"
            if (bible.avoidedVocab.isNotEmpty()) {
                lines += "- avoided vocab: ${bible.avoidedVocab.joinToString(", ")}"
            }
        }
        lines += ""
        lines += "## Publication (T8)"
        if (account.schedule.isNotBlank() || account.captionTone.isNotBlank() || account.hashtags.isNotEmpty()) {
            lines += "- base time: ${account.schedule} (AR) · caption tone: ${account.captionTone}"
            lines += "- hashtags: ${account.hashtags.joinToString(" ") { "#$it" }}"
        } else {
            lines += "- no publication block"
        }
        lines += ""
        lines += "## Live production (${scriptSlugs.size} scripts · ${packageSlugs.size} packages)"
        for (slug in scriptSlugs) {
            lines += "- script: `$slug`"
        }
        for (slug in packageSlugs) {
            lines += "- package: `salidas/$slug/`"
        }
        lines += ""
        return lines.joinToString("\n")
    }

    /** Identity sheet output directory inside a payload. */
    fun sheetsDir(payloadRoot: Path): Path =
        payloadRoot.resolve("fabrica-guiones").resolve("identidad")

    /** True when the account has a generated color-pack tokens file. */
    fun colorPackExists(payloadRoot: Path, accountId: String): Boolean =
        payloadRoot.resolve("download").resolve("color-pack")
            .resolve(accountId).resolve("tokens.json")
            .let { Files.isRegularFile(it) }

    /** The light-scheme palette roles present in the account color-pack. */
    fun paletteOf(payloadRoot: Path, accountId: String): List<Pair<String, String>> {
        val file = payloadRoot.resolve("download").resolve("color-pack")
            .resolve(accountId).resolve("tokens.json")
        if (!Files.isRegularFile(file)) return emptyList()
        val root = runCatching {
            Json.parseToJsonElement(Files.readString(file)) as? JsonObject
        }.getOrNull() ?: return emptyList()
        val light = root["light"] as? JsonObject ?: return emptyList()
        return PALETTE_ROLES.mapNotNull { role ->
            val hex = ((light[role]) as? JsonPrimitive)?.contentOrNull
                ?.takeIf { it.isNotBlank() }
            if (hex == null) null else role to hex
        }
    }

    /** Packages of a payload with poster existence resolved against disk. */
    fun packagesOf(payloadRoot: Path): List<IdentityPackageInput> {
        val salidas = payloadRoot.resolve("fabrica-guiones").resolve("salidas")
        return ManifestIndex.scan(payloadRoot).map { entry ->
            val dir = salidas.resolve(entry.folder)
            IdentityPackageInput(
                slug = entry.folder,
                account = entry.account,
                voiceId = entry.voiceId,
                missingPosters = entry.posters.filter { poster ->
                    !Files.isRegularFile(dir.resolve(poster))
                },
            )
        }
    }

    /**
     * Reads the legacy accounts (with recipe, band and publication)
     * from `fabrica-guiones/cuentas.yml`, in file order. Null when the
     * legacy file does not exist.
     */
    fun readLegacyAccounts(payloadRoot: Path): List<IdentityAccountInput>? {
        val file = payloadRoot.resolve("fabrica-guiones").resolve("cuentas.yml")
        if (!Files.isRegularFile(file)) return null
        val parsed = yaml.decodeFromString<LegacyCuentasFile>(Files.readString(file))
        return parsed.cuentas.map { cuenta ->
            val receta = cuenta.receta
            val retiming = receta?.retiming
            val publication = parsed.publications[cuenta.id]
            IdentityAccountInput(
                id = cuenta.id,
                seed = cuenta.seed ?: "",
                variant = cuenta.variant ?: "",
                voiceId = cuenta.voz ?: "",
                personality = cuenta.personalidad ?: "",
                bandStyle = receta?.banda?.estilo,
                retimingGapS = retiming?.gapS,
                retimingHookPlusS = retiming?.hookPlusS,
                retimingCtaPlusS = retiming?.ctaPlusS,
                stacking = (receta?.apilar ?: emptyList()).map { entry ->
                    IdentityStackingInput(
                        on = entry.en ?: "",
                        card = entry.card ?: "",
                        paramsText = entry.params?.entries
                            ?.joinToString(", ") { (key, value) -> "$key=$value" } ?: "",
                    )
                },
                schedule = publication?.horario ?: "",
                captionTone = publication?.tonoCaption ?: "",
                hashtags = publication?.hashtags ?: emptyList(),
            )
        }
    }

    /** Reads the legacy bible essentials of one account, when present. */
    fun readLegacyBible(payloadRoot: Path, accountId: String): IdentityBibleInput? {
        val file = payloadRoot.resolve("fabrica-guiones").resolve("biblias")
            .resolve("$accountId.yml")
        if (!Files.isRegularFile(file)) return null
        val bible = runCatching {
            yaml.decodeFromString<LegacyBibleFile>(Files.readString(file))
        }.getOrNull() ?: return null
        return IdentityBibleInput(
            tone = bible.tono ?: "",
            treatment = bible.tratamiento ?: "",
            maxWords = bible.maxPalabras,
            averageMax = bible.promedioMax,
            avoidedVocab = bible.vocabEvitado ?: emptyList(),
            preferredVocab = bible.vocabPreferido ?: emptyList(),
        )
    }

    @Serializable
    private data class LegacyCuentasFile(
        val cuentas: List<LegacyCuenta> = emptyList(),
        @SerialName("publicacion_por_cuenta") val publications: Map<String, LegacyPublication> = emptyMap(),
    )

    @Serializable
    private data class LegacyCuenta(
        val id: String,
        val seed: String? = null,
        val variant: String? = null,
        val voz: String? = null,
        val personalidad: String? = null,
        val receta: LegacyReceta? = null,
    )

    @Serializable
    private data class LegacyReceta(
        val retiming: LegacyRetiming? = null,
        val apilar: List<LegacyApilar> = emptyList(),
        val banda: LegacyBanda? = null,
    )

    @Serializable
    private data class LegacyRetiming(
        @SerialName("gap_s") val gapS: Double? = null,
        @SerialName("hook_plus_s") val hookPlusS: Double? = null,
        @SerialName("cta_plus_s") val ctaPlusS: Double? = null,
    )

    @Serializable
    private data class LegacyApilar(
        val en: String? = null,
        val card: String? = null,
        val params: Map<String, String>? = null,
    )

    @Serializable
    private data class LegacyBanda(
        val estilo: String? = null,
    )

    @Serializable
    private data class LegacyPublication(
        val horario: String? = null,
        @SerialName("tono_caption") val tonoCaption: String? = null,
        val hashtags: List<String> = emptyList(),
    )

    @Serializable
    private data class LegacyBibleFile(
        val tono: String? = null,
        val tratamiento: String? = null,
        @SerialName("max_palabras") val maxPalabras: Int? = null,
        @SerialName("promedio_max") val promedioMax: Int? = null,
        @SerialName("vocab_evitado") val vocabEvitado: List<String>? = null,
        @SerialName("vocab_preferido") val vocabPreferido: List<String>? = null,
    )

    companion object {
        val PALETTE_ROLES = listOf(
            "primary", "on-primary", "primary-container", "secondary",
            "surface", "on-surface", "surface-variant", "outline",
        )
    }
}
