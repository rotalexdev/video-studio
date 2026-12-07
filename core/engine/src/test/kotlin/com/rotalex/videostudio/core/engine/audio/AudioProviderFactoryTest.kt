package com.rotalex.videostudio.core.engine.audio

import java.nio.file.Path
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import org.junit.jupiter.api.Test

class AudioProviderFactoryTest {
    private val fakeLocator: (String, Path?) -> Path? = { _, _ -> Path.of("/fake/bin") }
    private val missingLocator: (String, Path?) -> Path? = { _, _ -> null }

    @Test
    fun `mock tts resolves to the mock provider`() {
        val factory = AudioProviderFactory(binaryLocator = fakeLocator)

        assertTrue(factory.createTts("mock") is MockProvider)
    }

    @Test
    fun `zai resolves for tts and asr through the locator`() {
        val factory = AudioProviderFactory(binaryLocator = fakeLocator)

        assertTrue(factory.createTts("zai") is ZaiCliProvider)
        assertTrue(factory.createAsr("zai") is ZaiCliProvider)
    }

    @Test
    fun `zai without a binary is a configuration error`() {
        val factory = AudioProviderFactory(binaryLocator = missingLocator)

        val error = assertFailsWith<IllegalArgumentException> {
            factory.createTts("zai")
        }

        assertTrue(error.message!!.contains("not found"), error.message)
    }

    @Test
    fun `mock asr is a configuration error`() {
        val factory = AudioProviderFactory(binaryLocator = fakeLocator)

        val error = assertFailsWith<IllegalArgumentException> {
            factory.createAsr("mock")
        }

        assertTrue(error.message!!.contains("does not support ASR"), error.message)
    }

    @Test
    fun `audiocpp requires family and model path`() {
        val factory = AudioProviderFactory(binaryLocator = fakeLocator)

        val missing = assertFailsWith<IllegalArgumentException> {
            factory.createTts("audiocpp")
        }
        assertTrue(missing.message!!.contains("family"), missing.message)

        val provider = factory.createTts(
            "audiocpp",
            AudioProviderConfig(family = "kokoro_tts", modelPath = Path.of("/models/kokoro")),
        )
        assertTrue(provider is AudioCppCliProvider)
    }

    @Test
    fun `audiocpp server requires a model id`() {
        val factory = AudioProviderFactory(binaryLocator = fakeLocator)

        val missing = assertFailsWith<IllegalArgumentException> {
            factory.createAsr("audiocpp-server")
        }
        assertTrue(missing.message!!.contains("model"), missing.message)

        val provider = factory.createAsr(
            "audiocpp-server",
            AudioProviderConfig(model = "kokoro"),
        )
        assertTrue(provider is AudioCppServerProvider)
    }

    @Test
    fun `openai resolves to the compatible provider`() {
        val factory = AudioProviderFactory(binaryLocator = fakeLocator)

        val provider = factory.createTts(
            "openai",
            AudioProviderConfig(model = "gpt-4o-mini-tts", apiKey = "secret"),
        )

        assertTrue(provider is OpenAiCompatibleProvider)
        assertFalse(provider is AudioCppServerProvider)
    }

    @Test
    fun `unknown provider is a configuration error`() {
        val factory = AudioProviderFactory(binaryLocator = fakeLocator)

        val error = assertFailsWith<IllegalArgumentException> {
            factory.createTts("bogus")
        }

        assertTrue(error.message!!.contains("Unknown provider"), error.message)
    }
}
