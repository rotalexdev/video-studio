package com.rotalex.videostudio.core.engine.identity

import com.rotalex.videostudio.core.domain.VoiceProfile
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.jupiter.api.io.TempDir

class IdentityCheckerTest {

    @TempDir
    lateinit var root: Path

    private val checker = IdentityChecker()

    private fun account(
        id: String,
        voice: String = "em_alex",
        band: String? = "percusion",
    ) = IdentityAccountInput(id = id, voiceId = voice, bandStyle = band)

    @Test
    fun `check emits C5 C4 C1 C2 C3 in legacy order`() {
        val findings = checker.check(
            accounts = listOf(
                account("acc-a"),
                account("acc-b", voice = "tongtong"),
                account("acc-c", band = "percusion"),
            ),
            scriptAccounts = listOf(
                "ok-acc-a" to "acc-a",
                "huerfano-x" to "ghost",
            ),
            packages = listOf(
                IdentityPackageInput(slug = "ok-pkg", account = "acc-a", voiceId = "em_alex"),
                IdentityPackageInput(slug = "voz-mala", account = "acc-a", voiceId = "otra"),
                IdentityPackageInput(
                    slug = "sin-poster",
                    account = "acc-b",
                    voiceId = "tongtong",
                    missingPosters = listOf("covers/x.png"),
                ),
                IdentityPackageInput(slug = "fantasma", account = "ghost", voiceId = "em_alex"),
            ),
            colorPackExistsByAccount = mapOf(
                "acc-a" to true,
                "acc-b" to false,
                "acc-c" to false,
            ),
        )

        assertEquals(
            listOf(
                "C5-banda-unica",
                "C4-color-pack",
                "C4-color-pack",
                "C1-cuenta-registrada",
                "C2-voz-cuenta",
                "C3-poster-existe",
                "C1-cuenta-registrada",
            ),
            findings.map { it.rule },
        )
        val c5 = findings.first()
        assertEquals("acc-a", c5.account)
        assertTrue(c5.detail.contains("acc-a, acc-b, acc-c"), c5.detail)
        assertTrue(c5.detail.contains("shared sonic footprint"), c5.detail)
        val c2 = findings.single { it.rule == "C2-voz-cuenta" }
        assertEquals("FAIL", c2.severity)
        assertTrue(c2.detail.contains("vozId=otra"), c2.detail)
        assertTrue(c2.detail.contains("!= em_alex"), c2.detail)
        val c3 = findings.single { it.rule == "C3-poster-existe" }
        assertEquals("acc-b", c3.account)
        assertTrue(c3.detail.contains("missing covers/x.png"), c3.detail)
    }

    @Test
    fun `consistent matrix yields no findings`() {
        val findings = checker.check(
            accounts = listOf(account("acc-a", band = "pad")),
            scriptAccounts = listOf("ok-acc-a" to "acc-a"),
            packages = listOf(
                IdentityPackageInput(slug = "ok-pkg", account = "acc-a", voiceId = "em_alex"),
            ),
            colorPackExistsByAccount = mapOf("acc-a" to true),
        )
        assertTrue(findings.isEmpty(), findings.toString())
    }

    @Test
    fun `sheet renders every section with graceful empties`() {
        val text = checker.sheet(
            account = IdentityAccountInput(
                id = "acc-a",
                seed = "#C62828",
                variant = "vibrant",
                voiceId = "em_alex",
                personality = "directo",
                bandStyle = "percusion",
                retimingGapS = 0.33,
                retimingHookPlusS = 0.6,
                retimingCtaPlusS = 0.9,
                stacking = listOf(
                    IdentityStackingInput(on = "dato", card = "emphasis/spotlight", paramsText = "radius=0.55"),
                ),
                schedule = "18:00",
                captionTone = "directo",
                hashtags = listOf("estoico", "rutina"),
            ),
            voice = VoiceProfile(
                id = "em_alex",
                label = "Alex",
                voiceId = "zai-alex",
                speed = 1.05,
                wpmEst = 165,
            ),
            bible = IdentityBibleInput(
                tone = "seco",
                treatment = "directo",
                maxWords = 18,
                averageMax = 12,
                avoidedVocab = listOf("tuteo"),
            ),
            palette = listOf("primary" to "#C62828"),
            scriptSlugs = listOf("uno-acc-a"),
            packageSlugs = listOf("pkg-uno"),
        )

        assertTrue(text.contains("# Identity — acc-a"), text)
        assertTrue(text.contains("seed: `#C62828`"), text)
        assertTrue(text.contains("primary: `#C62828`"), text)
        assertTrue(text.contains("zai `zai-alex` @ speed 1.05"), text)
        assertTrue(text.contains("planning wpm: 165"), text)
        assertTrue(text.contains("gap 0.33s"), text)
        assertTrue(text.contains("stack `dato` -> emphasis/spotlight radius=0.55"), text)
        assertTrue(text.contains("band: percusion"), text)
        assertTrue(text.contains("tone: seco"), text)
        assertTrue(text.contains("max 18 words/sentence (avg ≤ 12)"), text)
        assertTrue(text.contains("avoided vocab: tuteo"), text)
        assertTrue(text.contains("base time: 18:00 (AR)"), text)
        assertTrue(text.contains("hashtags: #estoico #rutina"), text)
        assertTrue(text.contains("Live production (1 scripts · 1 packages)"), text)
        assertTrue(text.contains("- script: `uno-acc-a`"), text)
        assertTrue(text.contains("- package: `salidas/pkg-uno/`"), text)

        val empty = checker.sheet(
            account = IdentityAccountInput(id = "vacia"),
            voice = null,
            bible = null,
            palette = emptyList(),
            scriptSlugs = emptyList(),
            packageSlugs = emptyList(),
        )
        assertTrue(empty.contains("no generated color-pack"), empty)
        assertTrue(empty.contains("no publication block"), empty)
        assertTrue(empty.contains("Live production (0 scripts · 0 packages)"), empty)
    }

    @Test
    fun `legacy accounts parse recipe band and publication`() {
        val fabrica = root.resolve("fabrica-guiones")
        Files.createDirectories(fabrica)
        Files.writeString(
            fabrica.resolve("cuentas.yml"),
            """
            cuentas:
              - id: acc-a
                seed: "#C62828"
                variant: vibrant
                voz: em_alex
                personalidad: directo
                receta:
                  retiming: { gap_s: 0.33, hook_plus_s: 0.6, cta_plus_s: 0.9 }
                  apilar:
                    - { en: dato, card: emphasis/spotlight, params: { radius: 0.55 } }
                  banda: { estilo: percusion, gain_db: -18 }
              - id: acc-b
                seed: s2
                variant: v2
                voz: tongtong
            publicacion_por_cuenta:
              acc-a: { horario: "18:00", tono_caption: directo, hashtags: [rutina] }
            """.trimIndent(),
        )

        val accounts = checker.readLegacyAccounts(root)!!

        assertEquals(2, accounts.size)
        val a = accounts[0]
        assertEquals("em_alex", a.voiceId)
        assertEquals("percusion", a.bandStyle)
        assertEquals(0.33, a.retimingGapS)
        assertEquals(1, a.stacking.size)
        assertEquals("dato", a.stacking[0].on)
        assertEquals("emphasis/spotlight", a.stacking[0].card)
        assertTrue(a.stacking[0].paramsText.contains("radius"), a.stacking[0].paramsText)
        assertEquals("18:00", a.schedule)
        assertEquals("directo", a.captionTone)
        assertEquals(listOf("rutina"), a.hashtags)
        assertEquals(null, accounts[1].bandStyle)
        assertEquals(null, checker.readLegacyAccounts(root.resolve("missing")))
    }

    @Test
    fun `legacy bible and palette read from disk`() {
        val fabrica = root.resolve("fabrica-guiones")
        val biblias = fabrica.resolve("biblias")
        Files.createDirectories(biblias)
        Files.writeString(
            biblias.resolve("acc-a.yml"),
            """
            tono: seco
            tratamiento: directo
            max_palabras: 18
            promedio_max: 12
            vocab_evitado: [tuteo]
            """.trimIndent(),
        )
        val bible = checker.readLegacyBible(root, "acc-a")!!
        assertEquals("seco", bible.tone)
        assertEquals(18, bible.maxWords)
        assertEquals(listOf("tuteo"), bible.avoidedVocab)
        assertEquals(null, checker.readLegacyBible(root, "ghost"))

        val colorPack = root.resolve("download/color-pack/acc-a")
        Files.createDirectories(colorPack)
        Files.writeString(
            colorPack.resolve("tokens.json"),
            """{"light": {"primary": "#C62828", "secondary": "#111111", "other-role": "#000000"}}""",
        )
        assertTrue(checker.colorPackExists(root, "acc-a"))
        assertEquals(
            listOf("primary" to "#C62828", "secondary" to "#111111"),
            checker.paletteOf(root, "acc-a"),
        )
        assertEquals(false, checker.colorPackExists(root, "ghost"))
        assertTrue(checker.paletteOf(root, "ghost").isEmpty())
    }

    @Test
    fun `packages resolve posters against disk`() {
        val pkg = root.resolve("fabrica-guiones/salidas/pkg-a")
        Files.createDirectories(pkg.resolve("covers"))
        Files.writeString(pkg.resolve("covers/ok.png"), "x")
        Files.writeString(
            pkg.resolve("manifest.json"),
            """{"guion": {"sha256": "abc", "cuenta": "acc-a"}, "voz": {"vozId": "em_alex"}, """ +
                """"posters": [{"file": "covers/ok.png"}, {"file": "covers/missing.png"}]}""",
        )

        val packages = checker.packagesOf(root)

        assertEquals(1, packages.size)
        assertEquals("acc-a", packages.single().account)
        assertEquals("em_alex", packages.single().voiceId)
        assertEquals(listOf("covers/missing.png"), packages.single().missingPosters)
    }
}
