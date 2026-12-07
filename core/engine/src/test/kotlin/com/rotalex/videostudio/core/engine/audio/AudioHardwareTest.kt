package com.rotalex.videostudio.core.engine.audio

import com.rotalex.videostudio.core.domain.HardwareDevice
import com.rotalex.videostudio.core.domain.HardwareProfile
import com.rotalex.videostudio.core.domain.ModelSpec
import java.io.File
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

class AudioHardwareTest {
    @TempDir
    lateinit var temp: Path

    private val planner = DevicePlanner()

    private fun profile(
        ramGb: Double = 16.0,
        cores: Int = 8,
        devices: List<HardwareDevice> = listOf(HardwareDevice(name = "RTX GPU", kind = "gpu")),
    ): HardwareProfile = HardwareProfile(
        os = "Linux",
        arch = "amd64",
        cpuCores = cores,
        ramGb = ramGb,
        devices = devices,
    )

    private fun spec(
        backends: List<String>,
        minRamGb: Double? = 8.0,
    ): ModelSpec = ModelSpec(
        id = "kokoro-es",
        family = "audiocpp",
        tasks = listOf("tts"),
        languages = listOf("es"),
        backends = backends,
        minRamGb = minRamGb,
    )

    @Test
    fun `gpu backend is chosen when ram is enough`() {
        val plan = planner.plan(profile(), spec(listOf("cuda", "cpu")))

        assertEquals("cuda", plan.backend)
        assertEquals("RTX GPU", plan.device)
        assertEquals(8, plan.threads)
        assertTrue(plan.reason.contains("RTX GPU"), plan.reason)
    }

    @Test
    fun `best expands to the first gpu backend`() {
        val plan = planner.plan(profile(), spec(listOf("best")))

        assertEquals("cuda", plan.backend)
    }

    @Test
    fun `spec backend order wins among gpu backends`() {
        val plan = planner.plan(profile(), spec(listOf("vulkan", "cuda")))

        assertEquals("vulkan", plan.backend)
    }

    @Test
    fun `insufficient ram falls back to cpu with the reason recorded`() {
        val plan = planner.plan(profile(ramGb = 2.0), spec(listOf("cuda", "cpu")))

        assertEquals("cpu", plan.backend)
        assertTrue(plan.reason.contains("RAM"), plan.reason)
    }

    @Test
    fun `without a gpu device the cpu backend is chosen`() {
        val plan = planner.plan(profile(devices = emptyList()), spec(listOf("cuda", "cpu")))

        assertEquals("cpu", plan.backend)
        assertNull(plan.device)
        assertTrue(plan.reason.contains("GPU"), plan.reason)
    }

    @Test
    fun `probe combines system facts with injected devices`() {
        val probe = HardwareProbe(deviceLister = {
            listOf(HardwareDevice(name = "RTX GPU", kind = "gpu"))
        }).probe()

        assertTrue(probe.os.isNotEmpty())
        assertTrue(probe.arch.isNotEmpty())
        assertTrue(probe.cpuCores >= 1)
        assertTrue(probe.ramGb >= 0.0)
        assertEquals(listOf(HardwareDevice(name = "RTX GPU", kind = "gpu")), probe.devices)
    }

    @Test
    fun `binary locator finds executables on the given path entries`() {
        val binDir = Files.createDirectories(temp.resolve("bin"))
        val tool = binDir.resolve("mytool")
        Files.writeString(tool, "#!/bin/sh\n")
        File(tool.toUri()).setExecutable(true)
        val otherDir = Files.createDirectories(temp.resolve("other"))

        assertEquals(tool, BinaryLocator.locate("mytool", pathEntries = listOf(otherDir, binDir)))
        assertNull(BinaryLocator.locate("missing-tool", pathEntries = listOf(binDir)))
    }

    @Test
    fun `configured binary path wins over PATH`() {
        val binDir = Files.createDirectories(temp.resolve("bin"))
        val pathTool = binDir.resolve("mytool")
        Files.writeString(pathTool, "#!/bin/sh\n")
        File(pathTool.toUri()).setExecutable(true)
        val configured = temp.resolve("custom-tool")
        Files.writeString(configured, "#!/bin/sh\n")
        File(configured.toUri()).setExecutable(true)

        val found = BinaryLocator.locate(
            "mytool",
            configuredPath = configured,
            pathEntries = listOf(binDir),
        )

        assertEquals(configured, found)
        assertNotNull(found)
    }
}
