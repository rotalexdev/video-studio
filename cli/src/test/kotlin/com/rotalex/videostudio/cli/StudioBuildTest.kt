package com.rotalex.videostudio.cli

import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

class StudioBuildTest {
    @TempDir
    lateinit var temp: Path

    @Test
    fun `finds the unix gradle wrapper`() {
        val wrapper = Files.writeString(temp.resolve("gradlew"), "#!/bin/sh\n")

        assertEquals(wrapper, StudioBuild.wrapper(temp, windows = false))
    }

    @Test
    fun `finds the windows gradle wrapper`() {
        val wrapper = Files.writeString(temp.resolve("gradlew.bat"), "@echo off\r\n")

        assertEquals(wrapper, StudioBuild.wrapper(temp, windows = true))
    }

    @Test
    fun `reports a missing wrapper at the workspace root`() {
        val result = StudioBuild.run(temp) { _, _ -> 0 }

        assertEquals(StudioBuildResult.MissingWrapper, result)
    }

    @Test
    fun `builds the gradle command line for unix`() {
        val wrapper = temp.resolve("gradlew")

        assertEquals(
            listOf(wrapper.toString(), StudioBuild.GRADLE_TASK),
            StudioBuild.command(wrapper, windows = false),
        )
    }

    @Test
    fun `builds the gradle command line for windows`() {
        val wrapper = temp.resolve("gradlew.bat")

        assertEquals(
            listOf("cmd", "/c", wrapper.toString(), StudioBuild.GRADLE_TASK),
            StudioBuild.command(wrapper, windows = true),
        )
    }

    @Test
    fun `runs the wrapper in the workspace and returns the built assets`() {
        writeWrappers(temp)
        var ranCommand: List<String>? = null
        var ranRoot: Path? = null

        val result = StudioBuild.run(temp) { command, root ->
            ranCommand = command
            ranRoot = root
            Files.createDirectories(root.resolve("studio/web/build/dist/js/productionExecutable"))
            Files.writeString(root.resolve("studio/web/build/dist/js/productionExecutable/index.html"), "<html></html>")
            0
        }

        assertEquals(StudioBuild.GRADLE_TASK, ranCommand?.last())
        assertTrue(ranCommand!!.any { it.endsWith("gradlew") || it.endsWith("gradlew.bat") })
        assertEquals(temp, ranRoot)
        val success = result as? StudioBuildResult.Success
        assertNotNull(success)
        assertEquals(
            temp.resolve("studio/web/build/dist/js/productionExecutable"),
            success.assetsDir,
        )
    }

    @Test
    fun `reports the gradle exit code when the build fails`() {
        writeWrappers(temp)

        val result = StudioBuild.run(temp) { _, _ -> 7 }

        assertEquals(StudioBuildResult.BuildFailed(7), result)
    }

    @Test
    fun `reports a missing distribution when the build produces no index`() {
        writeWrappers(temp)

        val result = StudioBuild.run(temp) { _, _ -> 0 }

        assertEquals(StudioBuildResult.MissingDistribution, result)
    }

    private fun writeWrappers(root: Path) {
        Files.writeString(root.resolve("gradlew"), "#!/bin/sh\n")
        Files.writeString(root.resolve("gradlew.bat"), "@echo off\r\n")
    }

    @Test
    fun `finds the assets directory in a nested distribution`() {
        val executable = temp.resolve("studio/web/build/dist/js/productionExecutable")
        Files.createDirectories(executable)
        Files.writeString(executable.resolve("index.html"), "<html></html>")

        assertEquals(executable, StudioBuild.findAssets(temp))
    }

    @Test
    fun `finds no assets without a built distribution`() {
        assertEquals(null, StudioBuild.findAssets(temp))
    }
}
