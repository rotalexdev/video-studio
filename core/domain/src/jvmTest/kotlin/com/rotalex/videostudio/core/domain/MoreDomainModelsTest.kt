package com.rotalex.videostudio.core.domain

import kotlinx.serialization.json.Json
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MoreDomainModelsTest {
    private val json =
        Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
        }

    private fun roundTrip(value: VoiceProfile): VoiceProfile =
        json.decodeFromString<VoiceProfile>(json.encodeToString(value))

    @Test
    fun `voice profile defaults to spanish twenty four kilohertz`() {
        val voice =
            VoiceProfile(
                id = "em_alex",
                label = "Alex",
                voiceId = "em_alex",
                speed = 1.0,
                wpmEst = 150,
            )

        assertEquals("es", voice.language)
        assertEquals(0, voice.seed)
        assertEquals(24_000, voice.sampleRate)
        assertNull(voice.provider)
        val encoded = json.encodeToString(voice)
        assertTrue(encoded.contains("\"voice\":\"em_alex\""), encoded)
        assertEquals(voice, roundTrip(voice))
    }

    @Test
    fun `model spec defaults are empty and nullable`() {
        val spec = ModelSpec(id = "kokoro-82m")

        assertEquals("", spec.family)
        assertEquals(0L, spec.sizeBytes)
        assertNull(spec.minRamGb)
        assertNull(spec.commercialUse)
        assertNull(spec.sha256)
        assertTrue(spec.tasks.isEmpty())
        assertTrue(spec.backends.isEmpty())
    }

    @Test
    fun `catalog round-trips roles with the default serial name`() {
        val constraints =
            RoleConstraints(language = "es", commercial = true)
        val role =
            RoleBinding(
                role = "tts",
                candidates = listOf("kokoro", "piper"),
                constraints = constraints,
                defaultCandidate = "kokoro",
            )
        val provider =
            ProviderConfig(id = "local", kind = "audio-cpp", priority = 5)
        val catalog =
            AudioCatalog(
                roles = listOf(role),
                providers = listOf(provider),
            )

        assertEquals(1, catalog.version)
        val encoded = json.encodeToString(catalog)
        assertTrue(encoded.contains("\"default\":\"kokoro\""), encoded)
        assertEquals(catalog, json.decodeFromString<AudioCatalog>(encoded))
    }

    @Test
    fun `provider config defaults priority to zero`() {
        val provider =
            ProviderConfig(id = "cloud", kind = "http")

        assertEquals(0, provider.priority)
        assertNull(provider.binary)
        assertNull(provider.tokenEnv)
        assertNull(provider.timeoutMs)
    }

    @Test
    fun `tts and asr requests carry wav and spanish defaults`() {
        val voice =
            VoiceProfile(
                id = "em_alex",
                label = "Alex",
                voiceId = "em_alex",
                speed = 1.0,
                wpmEst = 150,
            )
        val tts =
            TtsRequest(text = "hola", voice = voice)
        val asr =
            AsrResult(text = "hola")

        assertEquals("wav", tts.format)
        assertEquals(24_000, tts.sampleRate)
        assertNull(tts.provider)
        assertEquals("es", asr.language)
        assertNull(asr.confidence)
    }

    @Test
    fun `tts result defaults to empty metrics and audio`() {
        val result =
            TtsResult(
                provider = "local",
                model = "kokoro",
                seed = 7,
                sha256 = "abc123",
                durationS = 1.5,
            )

        assertTrue(result.metrics.isEmpty())
        assertEquals(0, result.audio.size)
    }

    @Test
    fun `alignment result round-trips segments`() {
        val segment =
            AlignmentSegment(text = "hola", startS = 0.0, endS = 0.5)
        val result =
            AlignmentResult(segments = listOf(segment))

        assertEquals(result, json.decodeFromString<AlignmentResult>(json.encodeToString(result)))
    }

    @Test
    fun `style bible defaults match legacy word budgets`() {
        val bible =
            StyleBible(account = "demo", name = "legacy")

        assertEquals(18, bible.maxWords)
        assertEquals(12, bible.averageMax)
        assertEquals(false, bible.numbersRequireData)
        assertEquals(false, bible.requireNumberSource)
        assertNull(bible.notes)
        val encoded = json.encodeToString(bible)
        assertTrue(encoded.contains("\"max_words\":18"), encoded)
        assertTrue(encoded.contains("\"average_max\":12"), encoded)
    }

    @Test
    fun `account bundle defaults to no series theme or manifest`() {
        val account =
            Account(
                id = "demo",
                label = "Demo",
                seed = "#7C3AED",
                variant = "tonal-spot",
                voiceId = "em_alex",
            )
        val bible =
            StyleBible(account = "demo", name = "legacy")
        val bundle =
            AccountBundle(account = account, bible = bible)

        assertTrue(bundle.series.isEmpty())
        assertNull(bundle.theme)
        assertTrue(bundle.assets.isEmpty())
        assertTrue(bundle.manifest.isEmpty())
        assertEquals(bundle, json.decodeFromString<AccountBundle>(json.encodeToString(bundle)))
    }

    @Test
    fun `episode defaults to planned with canonical path keys`() {
        val episode =
            Episode(id = "ep-01", title = "Primero", scriptPath = "scripts/ep-01.yaml")

        assertEquals("planned", episode.status)
        assertNull(episode.angle)
        val encoded = json.encodeToString(episode)
        assertTrue(encoded.contains("\"script_path\":\"scripts/ep-01.yaml\""), encoded)
        val series =
            Series(
                account = "demo",
                id = "s1",
                name = "Serie",
                premise = "premisa",
                episodes = listOf(episode),
            )
        assertEquals(series, json.decodeFromString<Series>(json.encodeToString(series)))
    }

    @Test
    fun `doctor report round-trips findings`() {
        val finding =
            DoctorFinding(rule = "D1-ep-slug", detail = "script sin episodio")
        val report =
            ReferenceDoctorReport(
                findings = listOf(finding),
                scripts = 3,
                accounts = 1,
            )

        assertEquals(report, json.decodeFromString<ReferenceDoctorReport>(json.encodeToString(report)))
    }

    @Test
    fun `pipeline outcome defaults to empty detail and zero duration`() {
        val outcome =
            PipelineStepOutcome(stage = "daily", tool = "board", status = "PASSED")

        assertEquals("", outcome.label)
        assertEquals("", outcome.detail)
        assertEquals(0L, outcome.durationMs)
        val step =
            PipelineStep(stage = "daily", tool = "board", task = "T22", label = "Board", available = true)
        val plan =
            PipelinePlanReport(
                dryRun = true,
                stages = listOf("daily"),
                accounts = 2,
                steps = listOf(step),
            )
        assertEquals(plan, json.decodeFromString<PipelinePlanReport>(json.encodeToString(plan)))
    }

    @Test
    fun `publish kit defaults version one and round-trips`() {
        val files =
            PublishFiles(video = "video.mp4", covers = listOf("cover.png"), captionsSrt = "captions.srt")
        val tiktok =
            PublishPlatform(schedule = "07:30", charLimit = 2200)
        val platforms =
            PublishPlatforms(tiktok = tiktok, instagramReels = tiktok, youtubeShorts = tiktok)
        val kit =
            PublishKit(
                slug = "demo-01",
                scriptSha256 = "abc123",
                account = "demo",
                style = "direct",
                topic = "ahorro",
                durationS = 12.5,
                files = files,
                platforms = platforms,
                hashtags = listOf("viral"),
                captionTone = "direct",
                checklist = listOf("revisar"),
            )

        assertEquals(1, kit.version)
        assertNull(tiktok.caption)
        assertEquals(kit, json.decodeFromString<PublishKit>(json.encodeToString(kit)))
    }
}
