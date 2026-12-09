package com.rotalex.videostudio.studio.server

import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsBytes
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.server.testing.testApplication
import java.io.ByteArrayInputStream
import java.nio.file.Files
import java.nio.file.Path
import java.util.zip.ZipInputStream
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

class StudioExportTest {

    @TempDir
    lateinit var temp: Path

    private fun writeScript(relative: String = "scripts/demo.yaml") {
        val file = temp.resolve(relative)
        Files.createDirectories(file.parent)
        Files.writeString(
            file,
            """
            estilo: concept-drop
            cuenta: riqueza_mental
            duracion: 4
            voz_wpm: 155
            tema: Atencion
            beats:
              - id: definicion
                rol: Definicion
                t_in: 0
                t_out: 2
                on_screen: narrative/definition-card
                on_text: EL 92
                voz: El noventa y dos por ciento abandona antes temprano.
              - id: cta
                rol: CTA suave
                t_in: 2
                t_out: 4
                on_screen: host/follow-cta
                on_text: SEGUI LA CUENTA
                voz: Si el concepto te sirvio, segui la cuenta.
            """.trimIndent(),
        )
    }

    private fun unzip(bytes: ByteArray): Map<String, String> {
        val entries = linkedMapOf<String, String>()
        ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                if (!entry.isDirectory) {
                    entries[entry.name] = zip.readBytes().toString(Charsets.UTF_8)
                }
            }
        }
        return entries
    }

    @Test
    fun `export returns the publish kit zip`() = testApplication {
        writeScript()
        application {
            registerStudioRoutes(
                ProjectStore(temp.resolve("projects")),
                workspaceRoot = temp,
            )
        }

        val response = client.post("/api/export") {
            contentType(ContentType.Application.Json)
            setBody("""{"script":"scripts/demo.yaml"}""")
        }
        assertEquals(HttpStatusCode.OK, response.status, "body: ${response.bodyAsText()}")
        assertTrue(
            response.headers["Content-Type"]?.startsWith("application/zip") == true,
            "content type: ${response.headers["Content-Type"]}",
        )
        val disposition = response.headers["Content-Disposition"].orEmpty()
        assertTrue(disposition.contains("demo-publish-kit.zip"), "disposition: $disposition")

        val entries = unzip(response.bodyAsBytes())
        assertTrue(entries.containsKey("caption-tiktok.txt"), "entries: ${entries.keys}")
        assertTrue(entries.containsKey("caption-reels.txt"), "entries: ${entries.keys}")
        assertTrue(entries.containsKey("caption-shorts.txt"), "entries: ${entries.keys}")
        assertTrue(entries.getValue("caption-tiktok.txt").contains("EL 92"))
        val kit = entries.getValue("publish-kit.json")
        assertTrue(kit.contains("\"slug\": \"demo\""), "kit: $kit")
        assertTrue(kit.contains("\"account\": \"riqueza_mental\""), "kit: $kit")
    }

    @Test
    fun `export rejects missing and escaping scripts`() = testApplication {
        writeScript()
        application {
            registerStudioRoutes(
                ProjectStore(temp.resolve("projects")),
                workspaceRoot = temp,
            )
        }

        val missing = client.post("/api/export") {
            contentType(ContentType.Application.Json)
            setBody("""{"script":"scripts/nope.yaml"}""")
        }
        assertEquals(HttpStatusCode.BadRequest, missing.status)

        val escaping = client.post("/api/export") {
            contentType(ContentType.Application.Json)
            setBody("""{"script":"../secret.yaml"}""")
        }
        assertEquals(HttpStatusCode.BadRequest, escaping.status)

        val malformed = client.post("/api/export") {
            contentType(ContentType.Application.Json)
            setBody("""{"script":}""")
        }
        assertEquals(HttpStatusCode.BadRequest, malformed.status)
    }

    @Test
    fun `export route requires the session token`() = testApplication {
        writeScript()
        application {
            registerStudioRoutes(
                ProjectStore(temp.resolve("projects")),
                authToken = "s3cret-token",
                workspaceRoot = temp,
            )
        }

        assertEquals(HttpStatusCode.OK, client.get("/api/health").status)
        assertEquals(
            HttpStatusCode.Unauthorized,
            client.post("/api/export") {
                contentType(ContentType.Application.Json)
                setBody("""{"script":"scripts/demo.yaml"}""")
            }.status,
        )
        assertEquals(
            HttpStatusCode.OK,
            client.post("/api/export") {
                header("X-Studio-Token", "s3cret-token")
                contentType(ContentType.Application.Json)
                setBody("""{"script":"scripts/demo.yaml"}""")
            }.status,
        )
    }
}
