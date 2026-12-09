package com.rotalex.videostudio.spike

import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.geometry.Size
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import ma7moud3ly.fast.compose.FastComposeInfo
import ma7moud3ly.fast.compose.ui.ComposeCode
import ma7moud3ly.fast.compose.ui.FastComposeContent
import ma7moud3ly.fast.compose.ui.rememberComposeCode
import org.jetbrains.skia.EncodedImageFormat
import org.junit.jupiter.api.Test

class SpikeRenderTest {

    @Test
    fun `fast compose library version is the pinned spike version`() {
        assertEquals("0.3.0", FastComposeInfo.VERSION)
    }

    @Test
    fun `library renders the spike scene on JVM`() {
        var codeRef: ComposeCode? = null
        val scene = ImageComposeScene(width = 360, height = 640) {
            val code = rememberComposeCode(ImpactOpenSceneSource)
            codeRef = code
            FastComposeContent(code, entry = "ImpactOpenScene")
        }
        try {
            val deadline = System.currentTimeMillis() + 30_000
            while (System.currentTimeMillis() < deadline) {
                scene.render()
                val code = codeRef
                if (code != null && code.program != null && !code.isLoading) break
                Thread.sleep(100)
            }
            val code = assertNotNull(codeRef)
            assertTrue(code.diagnostics.isEmpty(), "diagnostics: ${code.diagnostics}")
            assertNotNull(code.program, "program stayed null")

            val image = runBlocking { scene.render() }
            val data = assertNotNull(image.encodeToData(EncodedImageFormat.PNG))
            val bytes = data.bytes
            assertTrue(bytes.size > 500, "png too small (${bytes.size} bytes): likely blank")
        } finally {
            scene.close()
        }
    }
}
