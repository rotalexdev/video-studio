package com.rotalex.videostudio.core.engine.voiceprint

import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.jupiter.api.io.TempDir

class VoiceprintCheckerTest {

    @TempDir
    lateinit var root: Path

    private fun voices() = mapOf(
        "em_alex" to VoiceprintEntry(zaiVoice = "tongtong", speed = 1.5, wpmEst = 166, measuredDurationS = 9.756),
        "em_santa" to VoiceprintEntry(zaiVoice = "tongtong", speed = 1.3, wpmEst = 150, measuredDurationS = 11.246),
        "ef_dora" to VoiceprintEntry(zaiVoice = "tongtong", speed = 1.5, wpmEst = 156, measuredDurationS = 10.448),
    )

    private fun accounts() = listOf(
        VoiceprintAccount("mentalidad_feroz", "em_alex"),
        VoiceprintAccount("estoico_diario", "em_santa"),
        VoiceprintAccount("riqueza_mental", "ef_dora"),
        VoiceprintAccount("fantasma", "no_existe"),
    )

    private fun checker(
        synth: VoiceSynthProvider = VoiceSynthProvider { _, _, _, _ -> SynthOutcome.Ok },
        asr: AsrProvider? = null,
        durations: Map<String, Double> = emptyMap(),
    ) = VoiceprintChecker(
        synthProvider = synth,
        asrProvider = asr,
        sleeper = Sleeper { },
        durationOf = { path -> durations[path.fileName.toString()] ?: 0.0 },
    )

    @Test
    fun `check flags missing alias shared fingerprint package mismatch and drift`() {
        val packages = listOf(
            VoicePackageInput(
                slug = "ok-pkg", account = "mentalidad_feroz",
                voiceId = "em_alex", zaiVoice = "tongtong", speed = 1.5, wpmEst = 166.0,
            ),
            VoicePackageInput(
                slug = "roto-pkg", account = "estoico_diario",
                voiceId = "em_alex", zaiVoice = "otra", speed = 9.9, wpmEst = 100.0,
            ),
            VoicePackageInput(slug = "sin-cuenta", account = "ghost"),
        )
        val scripts = listOf(
            VoiceScriptInput(slug = "drift-acc-a", account = "mentalidad_feroz", voiceWpm = 120),
            VoiceScriptInput(slug = "fine-acc-a", account = "mentalidad_feroz", voiceWpm = 160),
            VoiceScriptInput(slug = "sin-wpm-acc-a", account = "mentalidad_feroz", voiceWpm = null),
        )

        val findings = checker().check(accounts(), voices(), packages, scripts)

        val v1 = findings.single { it.rule == "V1-alias-existe" }
        assertEquals("FAIL", v1.severity)
        assertTrue(v1.detail.contains("fantasma"), v1.detail)

        val v2 = findings.single { it.rule == "V2-huella-unica" }
        assertEquals("AVISO", v2.severity)
        assertTrue(v2.detail.contains("mentalidad_feroz"), v2.detail)
        assertTrue(v2.detail.contains("riqueza_mental"), v2.detail)
        assertTrue(v2.detail.contains("tongtong@1.5"), v2.detail)

        val v3 = findings.filter { it.rule == "V3-paquete-huella" }
        assertEquals(4, v3.size, v3.toString())
        assertTrue(v3.all { it.severity == "FAIL" && it.detail.contains("roto-pkg") })

        val v4 = findings.single { it.rule == "V4-drift-wpm" }
        assertEquals("AVISO", v4.severity)
        assertTrue(v4.detail.contains("drift-acc-a"), v4.detail)
    }

    @Test
    fun `consistent matrix yields no findings`() {
        val findings = checker().check(
            accounts = listOf(VoiceprintAccount("mentalidad_feroz", "em_alex")),
            voices = voices(),
            packages = listOf(
                VoicePackageInput(
                    slug = "ok-pkg", account = "mentalidad_feroz",
                    voiceId = "em_alex", zaiVoice = "tongtong", speed = 1.5, wpmEst = 166.0,
                ),
            ),
            scripts = listOf(VoiceScriptInput("s", "mentalidad_feroz", 166)),
        )
        assertTrue(findings.isEmpty(), findings.toString())
    }

    @Test
    fun `probe retries once out of band and then lands in band`() {
        var calls = 0
        val synth = VoiceSynthProvider { _, _, _, out ->
            calls++
            if (calls == 1) {
                Files.writeString(out, "wav")
                SynthOutcome.Ok
            } else {
                SynthOutcome.Ok
            }
        }
        val durations = mutableMapOf<String, Double>()
        val checker = VoiceprintChecker(
            synthProvider = synth,
            sleeper = Sleeper { },
            durationOf = { path ->
                val value = if (calls == 1) 20.0 else 10.0
                durations[path.fileName.toString()] = value
                value
            },
        )

        val (rows, rateLimited) = checker.probe(
            accounts = listOf(VoiceprintAccount("mentalidad_feroz", "em_alex")),
            voices = voices(),
            referencePhrase = "frase de referencia de calibracion",
            tmpDir = root.resolve("tmp"),
            delayMs = 0,
        )

        assertEquals(false, rateLimited)
        assertEquals(2, calls)
        assertEquals("IN_BAND", rows.single().state)
        assertEquals(10.0, rows.single().durationS)
    }

    @Test
    fun `probe stops everything on rate limit`() {
        val synth = VoiceSynthProvider { _, voice, _, _ ->
            if (voice == "tongtong") SynthOutcome.RateLimited else SynthOutcome.Ok
        }
        val checker = VoiceprintChecker(synth, sleeper = Sleeper { }, durationOf = { 9.0 })

        val (rows, rateLimited) = checker.probe(
            accounts = listOf(
                VoiceprintAccount("mentalidad_feroz", "em_alex"),
                VoiceprintAccount("estoico_diario", "em_santa"),
            ),
            voices = voices(),
            referencePhrase = "frase",
            tmpDir = root.resolve("tmp"),
            delayMs = 0,
        )

        assertEquals(true, rateLimited)
        assertEquals(0, rows.size)
    }

    @Test
    fun `probe error and missing alias states`() {
        val synth = VoiceSynthProvider { _, _, _, _ -> SynthOutcome.Error("boom detail") }
        val checker = VoiceprintChecker(synth, sleeper = Sleeper { }, durationOf = { 0.0 })

        val (rows, rateLimited) = checker.probe(
            accounts = listOf(VoiceprintAccount("mentalidad_feroz", "em_alex")),
            voices = voices(),
            referencePhrase = "frase",
            tmpDir = root.resolve("tmp"),
            delayMs = 0,
        )

        assertEquals(false, rateLimited)
        assertEquals("ERROR", rows.single().state)
        assertEquals("boom detail", rows.single().detail)
    }

    @Test
    fun `probe asr overlap is informative`() {
        val reference = "El 92 por ciento de los que empiezan lo abandona"
        val asr = AsrProvider { "el 92 por ciento de los que empiezan" }
        val checker = VoiceprintChecker(
            synthProvider = VoiceSynthProvider { _, _, _, _ -> SynthOutcome.Ok },
            asrProvider = asr,
            sleeper = Sleeper { },
            durationOf = { 9.8 },
        )

        val (rows, _) = checker.probe(
            accounts = listOf(VoiceprintAccount("mentalidad_feroz", "em_alex")),
            voices = voices(),
            referencePhrase = reference,
            tmpDir = root.resolve("tmp"),
            delayMs = 0,
            withAsr = true,
        )

        val row = rows.single()
        assertEquals("IN_BAND", row.state)
        // Reference tokens (normalized set): el,92,por,ciento,de,los,que,empiezan,lo,abandona
        // ASR covers all but "abandona" and "lo" -> 8/10 = 0.8
        assertEquals(0.8, row.asrOverlap)
    }

    @Test
    fun `overlap uses the legacy local normalizer`() {
        val checker = VoiceprintChecker(VoiceSynthProvider { _, _, _, _ -> SynthOutcome.Ok })
        assertEquals(0.0, checker.overlap("", "algo"))
        assertEquals(1.0, checker.overlap("Hola MUNDO", "hola mundo otra"))
    }

    @Test
    fun `catalog parses voices measurements and reference phrase`() {
        val text = """
            mediciones:
              referencia: 'El 92 por ciento de los que empiezan lo abandona.'
            voces:
              em_alex:
                zai_voice: tongtong
                speed: 1.5
                wpm_est: 166
                medido:
                  duracion_s: 9.756
        """.trimIndent()

        val (voices, reference) = checker().parseCatalog(text)

        assertEquals("tongtong", voices.getValue("em_alex").zaiVoice)
        assertEquals(1.5, voices.getValue("em_alex").speed)
        assertEquals(166, voices.getValue("em_alex").wpmEst)
        assertEquals(9.756, voices.getValue("em_alex").measuredDurationS)
        assertEquals(
            "El 92 por ciento de los que empiezan lo abandona.",
            reference,
        )
    }
}
