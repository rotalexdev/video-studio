package com.rotalex.videostudio.core.accounts.legacy

import com.charleskorn.kaml.Yaml
import com.rotalex.videostudio.core.domain.Account
import com.rotalex.videostudio.core.domain.AccountBundle
import com.rotalex.videostudio.core.domain.Band
import com.rotalex.videostudio.core.domain.Episode
import com.rotalex.videostudio.core.domain.Publication
import com.rotalex.videostudio.core.domain.Recipe
import com.rotalex.videostudio.core.domain.RecipeTheme
import com.rotalex.videostudio.core.domain.Retiming
import com.rotalex.videostudio.core.domain.Series
import com.rotalex.videostudio.core.domain.Stacking
import com.rotalex.videostudio.core.domain.StyleBible
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import java.nio.file.Files
import java.nio.file.Path

/**
 * Reads the legacy `fabrica-guiones` account payload and maps it to the
 * canonical English account bundles.
 *
 * The reader never writes. [FileAccountStore][com.rotalex.videostudio.core.accounts.FileAccountStore]
 * validates the returned bundles before persisting them.
 */
internal class LegacyAccountReader(private val yaml: Yaml) {
    fun read(payload: Path): LegacyReadResult {
        val accountsFile = payload.resolve("cuentas.yml")
        require(Files.isRegularFile(accountsFile)) {
            "Missing cuentas.yml in $payload"
        }

        val legacy = yaml.decodeFromString(
            LegacyAccountsFile.serializer(),
            Files.readString(accountsFile),
        )
        require(legacy.cuentas.isNotEmpty()) { "cuentas.yml has no accounts" }

        val warnings = mutableListOf<String>()
        if (legacy.bios.isNotEmpty()) {
            warnings += "bio_por_cuenta is not imported yet; ${legacy.bios.size} entries were skipped"
        }
        val knownIds = legacy.cuentas.map { it.id }.toSet()
        legacy.publications.keys
            .filterNot { it in knownIds }
            .forEach { warnings += "publication for unknown account: $it" }

        val bibleDir = payload.resolve("biblias")
        val seriesDir = payload.resolve("series")
        val bundles = legacy.cuentas.map { account ->
            val bibleFile = bibleDir.resolve("${account.id}.yml")
            require(Files.isRegularFile(bibleFile)) {
                "Missing bible for ${account.id}: $bibleFile"
            }
            val bible = yaml.decodeFromString(
                LegacyBible.serializer(),
                Files.readString(bibleFile),
            )
            require(bible.cuenta == account.id) {
                "bible.cuenta ${bible.cuenta} does not match ${account.id}"
            }

            val series = readSeries(seriesDir, account.id)
            if (series.isEmpty()) warnings += "no series found for ${account.id}"

            AccountBundle(
                account = account.toAccount(legacy.publications[account.id]),
                bible = bible.toStyleBible(),
                series = series,
            )
        }

        return LegacyReadResult(accounts = bundles, warnings = warnings)
    }

    private fun readSeries(seriesDir: Path, accountId: String): List<Series> {
        if (!Files.isDirectory(seriesDir)) return emptyList()
        return Files.list(seriesDir).use { stream ->
            stream
                .filter { Files.isRegularFile(it) && it.fileName.toString().endsWith(".yml") }
                .map { yaml.decodeFromString(LegacySeries.serializer(), Files.readString(it)) }
                .filter { it.cuenta == accountId }
                .map { it.toSeries() }
                .toList()
                .sortedBy { it.id }
        }
    }
}

internal data class LegacyReadResult(
    val accounts: List<AccountBundle>,
    val warnings: List<String>,
)

@Serializable
private data class LegacyAccountsFile(
    val cuentas: List<LegacyAccount> = emptyList(),
    @SerialName("publicacion_por_cuenta") val publications: Map<String, LegacyPublication> = emptyMap(),
    @SerialName("bio_por_cuenta") val bios: Map<String, LegacyBio> = emptyMap(),
)

@Serializable
private data class LegacyAccount(
    val id: String,
    val seed: String,
    val variant: String,
    val voz: String,
    val personalidad: String? = null,
    val receta: LegacyRecipe = LegacyRecipe(),
)

@Serializable
private data class LegacyRecipe(
    val nombre: String = "default",
    val tema: LegacyTheme = LegacyTheme(),
    val retiming: LegacyRetiming = LegacyRetiming(),
    val apilar: List<LegacyStacking> = emptyList(),
    val banda: LegacyBand = LegacyBand(),
)

@Serializable
private data class LegacyTheme(
    val contrast: Int = 0,
    val dark: Boolean = false,
)

@Serializable
private data class LegacyRetiming(
    @SerialName("gap_s") val gapS: Double = 0.33,
    @SerialName("hook_plus_s") val hookPlusS: Double = 0.6,
    @SerialName("cta_plus_s") val ctaPlusS: Double = 0.9,
)

@Serializable
private data class LegacyStacking(
    val en: String,
    val card: String,
    val params: Map<String, String> = emptyMap(),
)

@Serializable
private data class LegacyBand(
    val estilo: String = "percusion",
    @SerialName("gain_db") val gainDb: Double = -18.0,
    @SerialName("duck_db") val duckDb: Double = -4.0,
    @SerialName("sfx_db") val sfxDb: Double = -12.0,
    val sfx: List<String> = emptyList(),
)

@Serializable
private data class LegacyPublication(
    val horario: String,
    @SerialName("tono_caption") val captionTone: String,
    val hashtags: List<String> = emptyList(),
)

@Serializable
private data class LegacyBio(
    val handle: String = "",
    val bio: String = "",
    val oferta: String = "",
)

@Serializable
private data class LegacyBible(
    val cuenta: String,
    val nombre: String,
    val tono: String = "",
    val tratamiento: String = "",
    @SerialName("max_palabras") val maxWords: Int = 18,
    @SerialName("promedio_max") val averageMax: Int = 12,
    @SerialName("vocab_preferido") val preferredVocab: List<String> = emptyList(),
    @SerialName("vocab_evitado") val avoidedVocab: List<String> = emptyList(),
    @SerialName("frases_prohibidas") val forbiddenPhrases: List<String> = emptyList(),
    @SerialName("cta_patrones") val ctaPatterns: List<String> = emptyList(),
    @SerialName("datos_con_numero") val numbersRequireData: Boolean = false,
    @SerialName("exigir_origen_numeros") val requireNumberSource: Boolean = false,
    val notas: String? = null,
)

@Serializable
private data class LegacySeries(
    val cuenta: String,
    val id: String,
    val nombre: String,
    val premisa: String,
    val episodios: List<LegacyEpisode> = emptyList(),
)

@Serializable
private data class LegacyEpisode(
    val n: Int,
    val tema: String,
    val angulo: String? = null,
    @SerialName("guion_slug") val scriptSlug: String? = null,
    @SerialName("estilo_sugerido") val suggestedStyle: String? = null,
)

private fun LegacyAccount.toAccount(publication: LegacyPublication?): Account = Account(
    id = id,
    label = id,
    seed = seed,
    variant = variant,
    personality = personalidad,
    voiceId = voz,
    recipe = Recipe(
        name = receta.nombre,
        theme = RecipeTheme(
            contrast = receta.tema.contrast,
            dark = receta.tema.dark,
        ),
        retiming = Retiming(
            gapS = receta.retiming.gapS,
            hookPlusS = receta.retiming.hookPlusS,
            ctaPlusS = receta.retiming.ctaPlusS,
        ),
        stacking = receta.apilar.map {
            Stacking(target = it.en, card = it.card, params = it.params)
        },
    ),
    band = Band(
        style = receta.banda.estilo,
        gainDb = receta.banda.gainDb,
        duckDb = receta.banda.duckDb,
        sfxDb = receta.banda.sfxDb,
        sfx = receta.banda.sfx,
    ),
    publication = publication?.let {
        Publication(
            schedule = it.horario,
            captionTone = it.captionTone,
            hashtags = it.hashtags,
        )
    },
)

private fun LegacyBible.toStyleBible(): StyleBible = StyleBible(
    account = cuenta,
    name = nombre,
    tone = tono,
    treatment = tratamiento,
    maxWords = maxWords,
    averageMax = averageMax,
    preferredVocab = preferredVocab,
    avoidedVocab = avoidedVocab,
    forbiddenPhrases = forbiddenPhrases,
    ctaPatterns = ctaPatterns,
    numbersRequireData = numbersRequireData,
    requireNumberSource = requireNumberSource,
    notes = notas,
)

private fun LegacySeries.toSeries(): Series = Series(
    account = cuenta,
    id = id,
    name = nombre,
    premise = premisa,
    episodes = episodios.map {
        Episode(
            id = it.n.toString(),
            title = it.tema,
            angle = it.angulo,
            scriptPath = it.scriptSlug?.let { slug -> "guiones/$slug.yaml" },
            suggestedStyle = it.suggestedStyle,
        )
    },
)
