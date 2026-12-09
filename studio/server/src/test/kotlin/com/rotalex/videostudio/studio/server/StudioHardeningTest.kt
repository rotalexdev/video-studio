package com.rotalex.videostudio.studio.server

import com.rotalex.videostudio.core.accounts.FileAccountStore
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.server.testing.testApplication
import java.nio.file.Path
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

class StudioHardeningTest {

    @TempDir
    lateinit var temp: Path

    @Test
    fun `oversized json bodies answer 413`() = testApplication {
        application {
            registerStudioRoutes(ProjectStore(temp.resolve("projects")))
        }

        val padding = "x".repeat(1024 * 1024 + 16)
        val response = client.post("/api/projects") {
            contentType(ContentType.Application.Json)
            setBody("""{"name":"Demo","account":"x","cues":[],"pad":"$padding"}""")
        }
        assertEquals(HttpStatusCode.PayloadTooLarge, response.status)
    }

    @Test
    fun `oversized account imports answer 413`() = testApplication {
        application {
            registerStudioRoutes(
                ProjectStore(temp.resolve("projects")),
                workspaceRoot = temp,
                accountStore = FileAccountStore(temp),
            )
        }

        val response = client.post("/api/accounts/import") {
            contentType(ContentType.Application.Zip)
            setBody(ByteArray(10 * 1024 * 1024 + 1) { it.toByte() })
        }
        assertEquals(HttpStatusCode.PayloadTooLarge, response.status)
    }

    @Test
    fun `binding beyond loopback without a token is refused`() {
        requireTokenForHost("127.0.0.1", null)
        requireTokenForHost("localhost", null)
        requireTokenForHost("::1", null)
        requireTokenForHost("0.0.0.0", "s3cret-token")

        assertFailsWith<IllegalStateException> { requireTokenForHost("0.0.0.0", null) }
        assertFailsWith<IllegalStateException> { requireTokenForHost("0.0.0.0", "  ") }
        assertFailsWith<IllegalStateException> { requireTokenForHost("192.168.1.10", null) }
    }
}
