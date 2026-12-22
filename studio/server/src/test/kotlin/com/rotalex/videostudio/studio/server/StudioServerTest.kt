package com.rotalex.videostudio.studio.server

import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.server.testing.testApplication
import java.nio.file.Files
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
    fun `projects routes require the session token`() = testApplication {
        application {
            registerStudioRoutes(ProjectStore(temp.resolve("projects")), authToken = "s3cret-token")
        }

        assertEquals(HttpStatusCode.OK, client.get("/api/health").status)
        assertEquals(HttpStatusCode.Unauthorized, client.get("/api/projects").status)
        assertEquals(
            HttpStatusCode.Unauthorized,
            client.get("/api/projects") { header("X-Studio-Token", "wrong") }.status,
        )
        assertEquals(
            HttpStatusCode.Unauthorized,
            client.post("/api/projects") {
                contentType(ContentType.Application.Json)
                setBody("""{"name":"Demo","account":"x","cues":[]}""")
            }.status,
        )
        assertEquals(
            HttpStatusCode.OK,
            client.get("/api/projects") { header("X-Studio-Token", "s3cret-token") }.status,
        )
        assertEquals(
            HttpStatusCode.Unauthorized,
            client.delete("/api/projects/demo").status,
        )
    }

    @Test
    fun `generated tokens are 64 hex chars and unique`() {
        val first = generateStudioToken()
        val second = generateStudioToken()

        assertEquals(64, first.length)
        assertTrue(first.all { it in '0'..'9' || it in 'a'..'f' })
        assertTrue(first != second)
    }

    @Test
    fun `serves shell and assets from the web distribution dir`() = testApplication {
        val assets = temp.resolve("dist")
        Files.createDirectories(assets)
        Files.writeString(assets.resolve("index.html"), "<html>shell-marker</html>")
        Files.writeString(assets.resolve("app.js"), "console.log(1)")
        Files.writeString(temp.resolve("secret.txt"), "secret-marker")
        application {
            registerStudioRoutes(ProjectStore(temp.resolve("projects")), assetsDir = assets)
        }

        val home = client.get("/")
        assertEquals(HttpStatusCode.OK, home.status)
        assertTrue(home.bodyAsText().contains("shell-marker"))

        val js = client.get("/assets/app.js")
        assertEquals(HttpStatusCode.OK, js.status)
        assertTrue(js.bodyAsText().contains("console.log"))

        // Bundle files also resolve at the root: index.html
        // references its script relatively (webApp.js), so the
        // same bytes must serve outside the /assets/ prefix.
        val rootJs = client.get("/app.js")
        assertEquals(HttpStatusCode.OK, rootJs.status)
        assertTrue(rootJs.bodyAsText().contains("console.log"))

        val missing = client.get("/missing.js")
        assertEquals(HttpStatusCode.NotFound, missing.status)

        val traversal = client.get("/assets/../secret.txt")
        assertEquals(HttpStatusCode.NotFound, traversal.status)
        assertTrue(!traversal.bodyAsText().contains("secret-marker"))
    }

    @Test
    fun `spa fallback serves the shell only for deep client routes`() =
        testApplication {
            val assets = temp.resolve("dist")
            Files.createDirectories(assets)
            Files.writeString(assets.resolve("index.html"), "<html>shell-marker</html>")
            Files.writeString(assets.resolve("webApp.js"), "bundle-marker")
            Files.writeString(temp.resolve("secret.txt"), "secret-marker")
            application {
                registerStudioRoutes(ProjectStore(temp.resolve("projects")), assetsDir = assets)
            }

            val deep = client.get("/projects/123")
            assertEquals(HttpStatusCode.OK, deep.status)
            assertTrue(deep.bodyAsText().contains("shell-marker"), "deep link must serve the shell")
            assertTrue(deep.headers["Content-Security-Policy"] != null, "fallback needs the CSP header")
            assertEquals("nosniff", deep.headers["X-Content-Type-Options"])

            val api = client.get("/api/does-not-exist")
            assertEquals(HttpStatusCode.NotFound, api.status)
            assertTrue(!api.bodyAsText().contains("shell-marker"), "api paths must never serve the shell")

            val missingJs = client.get("/missing.js")
            assertEquals(HttpStatusCode.NotFound, missingJs.status)
            assertTrue(!missingJs.bodyAsText().contains("shell-marker"), "file-like paths must never serve the shell")

            val missingCss = client.get("/assets/missing.css")
            assertEquals(HttpStatusCode.NotFound, missingCss.status)
            assertTrue(!missingCss.bodyAsText().contains("shell-marker"))

            val traversal = client.get("/../secret.txt")
            assertEquals(HttpStatusCode.NotFound, traversal.status)
            val traversalBody = traversal.bodyAsText()
            assertTrue(!traversalBody.contains("secret-marker"), "traversal must not serve the secret")
            assertTrue(!traversalBody.contains("shell-marker"), "traversal must not serve the shell")

            val encodedTraversal = client.get("/%2e%2e%2fsecret")
            assertEquals(HttpStatusCode.NotFound, encodedTraversal.status)
            val encodedBody = encodedTraversal.bodyAsText()
            assertTrue(!encodedBody.contains("secret-marker"), "encoded traversal must not serve the secret")
            assertTrue(!encodedBody.contains("shell-marker"), "encoded traversal must not serve the shell")

            val bundle = client.get("/webApp.js")
            assertEquals(HttpStatusCode.OK, bundle.status)
            assertTrue(bundle.bodyAsText().contains("bundle-marker"))

            val post = client.post("/projects/123")
            assertEquals(HttpStatusCode.NotFound, post.status)
            assertTrue(!post.bodyAsText().contains("shell-marker"), "only GET falls back to the shell")
        }

    @Test
    fun `serves i18n resources and rejects unknown languages`() = testApplication {
        application {
            registerStudioRoutes(ProjectStore(temp.resolve("projects")))
        }

        val es = client.get("/assets/i18n/es.json")
        val esBody = es.bodyAsText()
        assertEquals(HttpStatusCode.OK, es.status, "es body: $esBody")
        assertTrue(esBody.contains("Proyectos"), "es body: $esBody")

        val en = client.get("/assets/i18n/en.json")
        val enBody = en.bodyAsText()
        assertEquals(HttpStatusCode.OK, en.status, "en body: $enBody")
        assertTrue(enBody.contains("Projects"), "en body: $enBody")

        assertEquals(HttpStatusCode.NotFound, client.get("/assets/i18n/fr.json").status)
    }

    @Test
    fun `shell missing answers JSON 404`() = testApplication {
        application {
            registerStudioRoutes(
                ProjectStore(temp.resolve("projects")),
                assetsDir = temp.resolve("no-dist"),
            )
        }

        assertEquals(HttpStatusCode.NotFound, client.get("/").status)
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
