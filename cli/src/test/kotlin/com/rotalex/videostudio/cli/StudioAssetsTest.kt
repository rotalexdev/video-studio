package com.rotalex.videostudio.cli

import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

class StudioAssetsTest {
    @TempDir
    lateinit var temp: Path

    @Test
    fun `finds the assets directory in a nested distribution`() {
        val executable = temp.resolve("studio/web/build/dist/js/productionExecutable")
        Files.createDirectories(executable)
        Files.writeString(executable.resolve("index.html"), "<html></html>")

        assertEquals(executable, StudioAssets.findAssets(temp))
    }

    @Test
    fun `finds no assets without a built distribution`() {
        assertEquals(null, StudioAssets.findAssets(temp))
    }
}
