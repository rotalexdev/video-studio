package com.rotalex.videostudio.studio.server

import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import io.ktor.server.testing.testApplication
import java.nio.file.Path
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

class StudioThemeTest {

    @TempDir
    lateinit var temp: Path

    @Test
    fun `theme tokens and bundled list roundtrip`() = testApplication {
        application {
            registerStudioRoutes(ProjectStore(temp.resolve("projects")))
        }

        val tokens = client.get("/api/theme/estoico_diario")
        val body = tokens.bodyAsText()
        assertEquals(HttpStatusCode.OK, tokens.status, "theme body: $body")
        assertTrue(body.contains("\"account\":\"estoico_diario\""), "theme body: $body")
        assertTrue(body.contains("#51625d"), "light primary missing: $body")
        assertTrue(body.contains("#b8cac5"), "dark primary missing: $body")

        val missing = client.get("/api/theme/nope")
        val missingBody = missing.bodyAsText()
        assertEquals(HttpStatusCode.NotFound, missing.status)
        assertTrue(missingBody.contains("Unknown theme account"), "missing body: $missingBody")
        assertTrue(missingBody.contains("estoico_diario"), "missing body: $missingBody")

        val list = client.get("/api/theme")
        val listBody = list.bodyAsText()
        assertEquals(HttpStatusCode.OK, list.status, "list body: $listBody")
        assertTrue(listBody.contains("\"accounts\""), "list body: $listBody")
        assertTrue(listBody.contains("\"estoico_diario\""), "list body: $listBody")
        assertTrue(listBody.contains("\"mentalidad_feroz\""), "list body: $listBody")
        assertTrue(listBody.contains("\"riqueza_mental\""), "list body: $listBody")
    }

    @Test
    fun `theme routes require the session token`() = testApplication {
        application {
            registerStudioRoutes(
                ProjectStore(temp.resolve("projects")),
                authToken = "s3cret-token",
            )
        }

        assertEquals(HttpStatusCode.OK, client.get("/api/health").status)
        assertEquals(HttpStatusCode.Unauthorized, client.get("/api/theme").status)
        assertEquals(HttpStatusCode.Unauthorized, client.get("/api/theme/estoico_diario").status)
        assertEquals(
            HttpStatusCode.Unauthorized,
            client.get("/api/theme/estoico_diario") { header("X-Studio-Token", "wrong") }.status,
        )
        assertEquals(
            HttpStatusCode.OK,
            client.get("/api/theme/estoico_diario") { header("X-Studio-Token", "s3cret-token") }.status,
        )
        assertEquals(
            HttpStatusCode.OK,
            client.get("/api/theme") { header("X-Studio-Token", "s3cret-token") }.status,
        )
    }
}
