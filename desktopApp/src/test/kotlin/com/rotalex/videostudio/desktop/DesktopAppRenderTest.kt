package com.rotalex.videostudio.desktop

import androidx.compose.ui.ImageComposeScene
import com.rotalex.videostudio.core.domain.SceneCue
import com.rotalex.videostudio.core.domain.StudioProject
import com.rotalex.videostudio.shared.StudioState
import java.io.ByteArrayInputStream
import javax.imageio.ImageIO
import kotlin.test.assertTrue
import org.jetbrains.skia.EncodedImageFormat
import org.junit.jupiter.api.Test

class DesktopAppRenderTest {

    private fun loadedState(): StudioState = StudioState().load(
        StudioProject(
            id = "demo",
            name = "Demo",
            account = "riqueza_mental",
            cues = listOf(
                SceneCue(
                    beatId = "definicion",
                    onScreen = "narrative/definition-card",
                    onText = "EL 92",
                    startFrame = 0,
                    endFrame = 59,
                ),
                SceneCue(
                    beatId = "porque",
                    onScreen = "text/keyword-pop",
                    onText = "NO ES CAPACIDAD",
                    startFrame = 60,
                    endFrame = 119,
                ),
            ),
        ),
    )

    @Test
    fun `desktop app renders headlessly with a loaded project`() {
        assertTrue(captureMeanBrightness(loadedState()) > 5.0, "capture stayed blank")
    }

    @Test
    fun `desktop app renders the stage at double zoom`() {
        val zoomed = loadedState().copy(zoom = 2f)

        assertTrue(captureMeanBrightness(zoomed) > 5.0, "zoomed capture stayed blank")
    }

    private fun captureMeanBrightness(state: StudioState): Double {
        val scene =
            ImageComposeScene(width = 1280, height = 860) {
                DesktopStudioApp(initialState = state, loadOnStart = false)
            }
        try {
            var brightness = 0.0
            val deadline = System.currentTimeMillis() + 30_000
            while (System.currentTimeMillis() < deadline) {
                val image = scene.render()
                val png = image.encodeToData(EncodedImageFormat.PNG)?.bytes
                if (png != null && png.isNotEmpty()) {
                    brightness = meanBrightness(png)
                    if (brightness > 5.0) break
                }
                Thread.sleep(100)
            }
            return brightness
        } finally {
            scene.close()
        }
    }

    private fun meanBrightness(png: ByteArray): Double {
        val image = ImageIO.read(ByteArrayInputStream(png)) ?: return 0.0
        var total = 0L
        var sum = 0L
        var y = 0
        while (y < image.height) {
            var x = 0
            while (x < image.width) {
                val pixel = image.getRGB(x, y)
                sum += ((pixel shr 16) and 0xFF) + ((pixel shr 8) and 0xFF) + (pixel and 0xFF)
                total++
                x += 16
            }
            y += 16
        }
        return if (total == 0L) 0.0 else sum.toDouble() / total / 3.0
    }
}
