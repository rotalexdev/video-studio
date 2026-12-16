package com.rotalex.videostudio.androidapp

import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class EndpointInputValidationTest {
    @Test
    fun `blank url asks for the url first`() {
        val result = validateEndpointInput(baseUrl = "   ", token = "s3cret")

        assertEquals(EndpointInputValidation.Invalid("Enter the studio URL first."), result)
    }

    @Test
    fun `non http schemes are rejected with the scheme message`() {
        val ftp = validateEndpointInput(baseUrl = "ftp://studio.example.com", token = "")
        val bare = validateEndpointInput(baseUrl = "studio.example.com", token = "")

        assertEquals(
            EndpointInputValidation.Invalid("The studio URL must start with http:// or https://."),
            ftp,
        )
        assertEquals(ftp, bare)
    }

    @Test
    fun `uppercase scheme is rejected like the screen rejected it`() {
        val result = validateEndpointInput(baseUrl = "HTTPS://studio.example.com", token = "")

        assertTrue(result is EndpointInputValidation.Invalid)
    }

    @Test
    fun `valid input trims slashes and token whitespace`() {
        val result =
            validateEndpointInput(
                baseUrl = "  https://studio.example.com///  ",
                token = "  s3cret  ",
            )

        assertEquals(
            EndpointInputValidation.Valid(baseUrl = "https://studio.example.com", token = "s3cret"),
            result,
        )
    }

    @Test
    fun `valid input with a blank token saves a null token`() {
        val result =
            validateEndpointInput(baseUrl = "http://10.0.2.2:8080/", token = "   ")

        assertEquals(
            EndpointInputValidation.Valid(baseUrl = "http://10.0.2.2:8080", token = null),
            result,
        )
    }

    @Test
    fun `intent endpoint persists only in the debug migration case`() {
        val configured =
            EndpointResolution.Configured(
                EndpointConfig(baseUrl = DEBUG_DEFAULT_BASE_URL, token = null),
            )

        assertTrue(
            shouldPersistIntentEndpoint(
                isDebuggable = true,
                resolution = configured,
                storedBaseUrl = null,
                intentUrl = null,
                intentToken = "dev-token",
            ),
        )
        assertFalse(
            shouldPersistIntentEndpoint(
                isDebuggable = false,
                resolution = configured,
                storedBaseUrl = null,
                intentUrl = null,
                intentToken = "dev-token",
            ),
        )
        assertFalse(
            shouldPersistIntentEndpoint(
                isDebuggable = true,
                resolution = EndpointResolution.Missing,
                storedBaseUrl = null,
                intentUrl = "http://10.0.2.2:8080",
                intentToken = null,
            ),
        )
        assertFalse(
            shouldPersistIntentEndpoint(
                isDebuggable = true,
                resolution = configured,
                storedBaseUrl = "https://stored.example.com",
                intentUrl = null,
                intentToken = "dev-token",
            ),
        )
        assertFalse(
            shouldPersistIntentEndpoint(
                isDebuggable = true,
                resolution = configured,
                storedBaseUrl = null,
                intentUrl = "  ",
                intentToken = null,
            ),
        )
    }
}
