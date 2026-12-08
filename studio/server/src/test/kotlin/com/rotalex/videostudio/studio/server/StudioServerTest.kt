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
        val healthBody = health.bodyAsText()
        if (!healthBody.contains("\"ok\"")) {
            throw AssertionError("health body was: $healthBody")
        }

        val created = client.post("/api/projects") {
            contentType(ContentType.Application.Json)
            setBody("""{"name":"Demo","account":"mentalidad_feroz","cues":[]}""")
        }
        val createdBody = created.bodyAsText()
        assertEquals(HttpStatusCode.Created, created.status, "create response: $createdBody")
        assertTrue(createdBody.contains("\"demo\""), "create body: $createdBody")

        val fetched = client.get("/api/projects/demo")
        assertEquals(HttpStatusCode.OK, fetched.status)
        assertTrue(fetched.bodyAsText().contains("Demo"))

        val saved = client.put("/api/projects/demo") {
            contentType(ContentType.Application.Json)
            setBody("""{"id":"demo","name":"Demo 2","account":"mentalidad_feroz","cues":[]}""")
        }
        val savedBody = saved.bodyAsText()
        assertEquals(HttpStatusCode.OK, saved.status, "put response: $savedBody")
        assertTrue(savedBody.contains("Demo 2"), "put body: $savedBody")

        val list = client.get("/api/projects")
        val listBody = list.bodyAsText()
        assertEquals(HttpStatusCode.OK, list.status, "list response: $listBody")
        assertTrue(listBody.contains("Demo 2"), "list body: $listBody")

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
