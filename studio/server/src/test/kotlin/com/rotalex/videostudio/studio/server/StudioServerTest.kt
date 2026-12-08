package com.rotalex.videostudio.studio.server

import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.server.testing.testApplication
import java.nio.file.Path
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

class StudioServerTest {

    @TempDir
    lateinit var temp: Path

    @Test
    fun `health and project CRUD roundtrip`() = testApplication {
        application {
            registerStudioRoutes(ProjectStore(temp.resolve("projects")))
        }

        val health = client.get("/api/health")
        assertEquals(HttpStatusCode.OK, health.status)
        assertTrue(health.bodyAsText().contains("\"ok\""))

        val created = client.post("/api/projects") {
            contentType(ContentType.Application.Json)
            setBody("""{"name":"Demo","account":"mentalidad_feroz","cues":[]}""")
        }
        assertEquals(HttpStatusCode.Created, created.status)
        assertTrue(created.bodyAsText().contains("\"demo\""))

        val fetched = client.get("/api/projects/demo")
        assertEquals(HttpStatusCode.OK, fetched.status)
        assertTrue(fetched.bodyAsText().contains("Demo"))

        val saved = client.put("/api/projects/demo") {
            contentType(ContentType.Application.Json)
            setBody("""{"id":"demo","name":"Demo 2","account":"mentalidad_feroz","cues":[]}""")
        }
        assertEquals(HttpStatusCode.OK, saved.status)
        assertTrue(saved.bodyAsText().contains("Demo 2"))

        val list = client.get("/api/projects")
        assertEquals(HttpStatusCode.OK, list.status)
        assertTrue(list.bodyAsText().contains("Demo 2"))

        assertEquals(HttpStatusCode.NoContent, client.delete("/api/projects/demo").status)
        assertEquals(HttpStatusCode.NotFound, client.get("/api/projects/demo").status)
    }

    @Test
    fun `missing project is a JSON 404 and bad ids are 400`() = testApplication {
        application {
            registerStudioRoutes(ProjectStore(temp.resolve("projects")))
        }

        val missing = client.get("/api/projects/nope")
        assertEquals(HttpStatusCode.NotFound, missing.status)
        assertTrue(missing.bodyAsText().contains("nope"))

        val badCreate = client.post("/api/projects") {
            contentType(ContentType.Application.Json)
            setBody("""{"name":"   ","account":"x","cues":[]}""")
        }
        assertEquals(HttpStatusCode.BadRequest, badCreate.status)
    }
}
