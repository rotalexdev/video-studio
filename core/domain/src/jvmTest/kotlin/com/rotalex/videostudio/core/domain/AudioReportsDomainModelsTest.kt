package com.rotalex.videostudio.core.domain

import kotlinx.serialization.json.Json
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AudioReportsDomainModelsTest {
    private val json =
        Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
        }

    @Test
    fun `audio qa finding defaults note to null and report round-trips`() {
        val finding =
            AudioQaFinding(severity = "WARN", rule = "A2-truncado", detail = "cola cortada")
        assertNull(finding.note)
        val beat =
            AudioBeatStats(
                id = "hook",
                durationS = 3.0,
                peak = 0.9,
                peakDbfs = -0.9,
                rmsDbfs = -18.0,
                rmsFinRatio = 0.5,
                tailSilencePct = 2.0,
                rate = 24_000,
                channels = 1,
                words = 8,
                durationRatio = null,
            )
        val pkg =
            AudioPackageQa(pkg = "ep1", current = true, state = "ok", beats = listOf(beat))
        val report =
            AudioQaReport(
                packages = listOf(pkg),
                findings = listOf(finding),
                packageCount = 1,
                beatCount = 1,
                fails = 0,
                accepted = 1,
                warnings = 1,
            )

        assertEquals(report, json.decodeFromString<AudioQaReport>(json.encodeToString(report)))
    }

    @Test
    fun `wav stats round-trip`() {
        val stats =
            WavStats(
                durationS = 12.5,
                peak = 0.99,
                peakDbfs = -0.1,
                rmsDbfs = -16.0,
                rmsFinRatio = 0.4,
                tailSilencePct = 5.0,
                rate = 24_000,
                channels = 1,
            )

        assertEquals(stats, json.decodeFromString<WavStats>(json.encodeToString(stats)))
    }

    @Test
    fun `bench report round-trips runs`() {
        val run =
            BenchRun(run = 1, durationS = 2.0, wallMs = 300, rtf = 0.15)
        val report =
            BenchReport(
                provider = "local",
                voice = "em_alex",
                textWords = 20,
                runs = listOf(run),
                medianRtf = 0.15,
                medianDurationS = 2.0,
            )

        assertEquals(report, json.decodeFromString<BenchReport>(json.encodeToString(report)))
    }

    @Test
    fun `hardware profile defaults to no devices and plan device is nullable`() {
        val profile =
            HardwareProfile(os = "linux", arch = "x86_64", cpuCores = 8, ramGb = 16.0)
        assertTrue(profile.devices.isEmpty())
        val plan =
            DevicePlan(backend = "cpu", threads = 4, reason = "sin gpu")
        assertNull(plan.device)
        val device =
            HardwareDevice(name = "RTX 4060", kind = "gpu")
        assertEquals(device, json.decodeFromString<HardwareDevice>(json.encodeToString(device)))
    }

    @Test
    fun `bible lint report round-trips checks`() {
        val check =
            BibleCheck(check = "cta_debil", ok = false, detail = "cta generico")
        val script =
            BibleScriptReport(slug = "ep1", account = "demo", failures = listOf("cta_debil"), checks = listOf(check))
        val report =
            BibleLintReport(scripts = listOf(script))

        assertEquals(report, json.decodeFromString<BibleLintReport>(json.encodeToString(report)))
    }

    @Test
    fun `model install spec defaults to no files`() {
        val spec =
            ModelInstallSpec()
        assertTrue(spec.files.isEmpty())
        val file =
            ModelInstallFile(path = "kokoro/model.onnx", sha256 = "abc123")
        val outcome =
            ModelInstallOutcome(
                packageId = "kokoro",
                modelsRoot = "models",
                verifiedFiles = 1,
                files = listOf(file.path),
            )
        assertEquals(outcome, json.decodeFromString<ModelInstallOutcome>(json.encodeToString(outcome)))
    }

    @Test
    fun `render qa report defaults tool and version`() {
        val item =
            RenderQaItem(name = "frames", ok = true, detail = "frames completos")
        val report =
            RenderQaReport(
                slug = "ep1",
                frames = 90,
                durationS = 3.0,
                fps = 30,
                resolution = "1080x1920",
                videoCodec = "h264",
                audioCodec = "aac",
                sha256 = "abc123",
                gate = true,
                items = listOf(item),
            )

        assertEquals("render_qa", report.tool)
        assertEquals("0.1.0", report.version)
    }

    @Test
    fun `render status round-trips with null report fields`() {
        val chunk =
            RenderChunkStatus(chunk = "chunk-000", framesFile = true, pngCount = 30)
        val status =
            RenderStatus(
                packageDir = "pkg/ep1",
                state = "CURRENT",
                chunks = listOf(chunk),
                assembledFrames = null,
                hasMp4 = false,
                mp4Bytes = 0,
                report = null,
                reportError = null,
            )

        assertEquals(status, json.decodeFromString<RenderStatus>(json.encodeToString(status)))
    }

    @Test
    fun `render gestor report defaults states and findings to empty`() {
        val pkg =
            RenderPackageState(slug = "ep1", state = "STALE", detail = "sha distinto")
        assertEquals(false, pkg.scriptCurrent)
        val report =
            RenderGestorReport(packages = 1, current = 0)

        assertTrue(report.states.isEmpty())
        assertTrue(report.findings.isEmpty())
        val full =
            RenderGestorReport(
                packages = 1,
                current = 0,
                states = listOf(pkg),
                findings = listOf(RenderGestorFinding(severity = "FAIL", rule = "G2-render-stale", detail = "stale")),
            )
        assertEquals(full, json.decodeFromString<RenderGestorReport>(json.encodeToString(full)))
    }
}
