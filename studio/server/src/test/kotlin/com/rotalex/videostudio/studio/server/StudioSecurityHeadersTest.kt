package com.rotalex.videostudio.studio.server

import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import io.ktor.server.testing.testApplication
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

class StudioSecurityHeadersTest {

    @TempDir
    lateinit var temp: Path

    @Test
    fun `every response carries nosniff and the studio CSP`() = testApplication {
        val assets = temp.resolve("dist")
        Files.createDirectories(assets)
        Files.writeString(assets.resolve("index.html"), "<html>shell-marker</html>")
        Files.writeString(assets.resolve("app.js"), "console.log(1)")
        application {
            registerStudioRoutes(
                ProjectStore(temp.resolve("projects")),
                assetsDir = assets,
            )
        }

        listOf("/api/health", "/api/projects", "/", "/assets/app.js").forEach { path ->
            val response = client.get(path)
            assertEquals(
                "nosniff",
                response.headers["X-Content-Type-Options"],
                "nosniff missing on $path",
            )
            val csp = response.headers["Content-Security-Policy"].orEmpty()
            assertTrue(csp.contains("default-src 'self'"), "CSP missing on $path: $csp")
            assertTrue(csp.contains("object-src 'none'"), "CSP missing on $path: $csp")
            assertTrue(csp.contains("connect-src 'self'"), "CSP missing on $path: $csp")
            assertTrue(csp.contains("'wasm-unsafe-eval'"), "CSP wasm allowance missing on $path: $csp")
        }

        val home = client.get("/")
        assertEquals(HttpStatusCode.OK, home.status)
        assertTrue(home.bodyAsText().contains("shell-marker"))
    }
}
