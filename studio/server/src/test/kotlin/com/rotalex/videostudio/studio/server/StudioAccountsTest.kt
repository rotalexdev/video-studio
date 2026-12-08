package com.rotalex.videostudio.studio.server

import com.rotalex.videostudio.core.accounts.FileAccountStore
import com.rotalex.videostudio.core.domain.Account
import com.rotalex.videostudio.core.domain.AccountBundle
import com.rotalex.videostudio.core.domain.Series
import com.rotalex.videostudio.core.domain.StyleBible
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsBytes
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.server.testing.testApplication
import java.nio.file.Path
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

class StudioAccountsTest {

    @TempDir
    lateinit var temp: Path

    private val json = Json { encodeDefaults = true }

    private fun sampleBundle(id: String = "demo", label: String = "Demo"): AccountBundle = AccountBundle(
        account = Account(
            id = id,
            label = label,
            seed = "#112233",
            variant = "neutral",
            voiceId = "em_alex",
        ),
        bible = StyleBible(
            account = id,
            name = label,
            tone = "direct",
            treatment = "clean",
        ),
        series = listOf(
            Series(
                account = id,
                id = "serie",
                name = "Serie",
                premise = "Premise",
            ),
        ),
    )

    @Test
    fun `accounts CRUD roundtrip from an empty store`() = testApplication {
        val root = temp.resolve("workspace")
        application {
            registerStudioRoutes(
                ProjectStore(root.resolve("projects")),
                accountStore = FileAccountStore(root),
            )
        }

        val empty = client.get("/api/accounts")
        assertEquals(HttpStatusCode.OK, empty.status)
        assertEquals("[]", empty.bodyAsText().trim())

        val created = client.post("/api/accounts") {
            contentType(ContentType.Application.Json)
            setBody(json.encodeToString(sampleBundle()))
        }
        val createdBody = created.bodyAsText()
        assertEquals(HttpStatusCode.Created, created.status, "create response: $createdBody")
        assertTrue(createdBody.contains("\"id\":\"demo\""), "create body: $createdBody")

        val duplicate = client.post("/api/accounts") {
            contentType(ContentType.Application.Json)
            setBody(json.encodeToString(sampleBundle()))
        }
        assertEquals(HttpStatusCode.Conflict, duplicate.status)

        val invalid = client.post("/api/accounts") {
            contentType(ContentType.Application.Json)
            setBody(json.encodeToString(sampleBundle(id = "Bad Id")))
        }
        assertEquals(HttpStatusCode.BadRequest, invalid.status)

        val list = client.get("/api/accounts")
        val listBody = list.bodyAsText()
        assertEquals(HttpStatusCode.OK, list.status)
        assertTrue(listBody.contains("\"id\":\"demo\""), "list body: $listBody")

        val fetched = client.get("/api/accounts/demo")
        val fetchedBody = fetched.bodyAsText()
        assertEquals(HttpStatusCode.OK, fetched.status)
        assertTrue(fetchedBody.contains("\"serie\""), "bundle body: $fetchedBody")

        val updated = client.put("/api/accounts/demo") {
            contentType(ContentType.Application.Json)
            setBody(json.encodeToString(sampleBundle(label = "Demo Renamed")))
        }
        val updatedBody = updated.bodyAsText()
        assertEquals(HttpStatusCode.OK, updated.status, "update response: $updatedBody")
        assertTrue(updatedBody.contains("Demo Renamed"), "update body: $updatedBody")

        val mismatch = client.put("/api/accounts/other") {
            contentType(ContentType.Application.Json)
            setBody(json.encodeToString(sampleBundle()))
        }
        assertEquals(HttpStatusCode.BadRequest, mismatch.status)

        val missingUpdate = client.put("/api/accounts/missing") {
            contentType(ContentType.Application.Json)
            setBody(json.encodeToString(sampleBundle(id = "missing")))
        }
        assertEquals(HttpStatusCode.NotFound, missingUpdate.status)

        val validation = client.post("/api/accounts/demo/validate")
        val validationBody = validation.bodyAsText()
        assertEquals(HttpStatusCode.OK, validation.status)
        assertTrue(validationBody.contains("\"valid\":true"), "validation body: $validationBody")

        assertEquals(HttpStatusCode.NotFound, client.post("/api/accounts/missing/validate").status)
        assertEquals(HttpStatusCode.NotFound, client.get("/api/accounts/missing").status)
        assertEquals(HttpStatusCode.NotFound, client.get("/api/accounts/missing/export").status)

        assertEquals(HttpStatusCode.NoContent, client.delete("/api/accounts/demo").status)
        assertEquals(HttpStatusCode.NotFound, client.delete("/api/accounts/demo").status)
        assertEquals("[]", client.get("/api/accounts").bodyAsText().trim())
    }

    @Test
    fun `export and import roundtrip through zip bundles`() = testApplication {
        val root = temp.resolve("workspace")
        application {
            registerStudioRoutes(
                ProjectStore(root.resolve("projects")),
                accountStore = FileAccountStore(root),
            )
        }

        val created = client.post("/api/accounts") {
            contentType(ContentType.Application.Json)
            setBody(json.encodeToString(sampleBundle()))
        }
        assertEquals(HttpStatusCode.Created, created.status)

        val exported = client.get("/api/accounts/demo/export")
        assertEquals(HttpStatusCode.OK, exported.status)
        assertTrue(
            exported.headers["Content-Type"]?.startsWith("application/zip") == true,
            "content type: ${exported.headers["Content-Type"]}",
        )
        val disposition = exported.headers["Content-Disposition"].orEmpty()
        assertTrue(disposition.contains("demo.zip"), "disposition: $disposition")
        val bundleBytes = exported.bodyAsBytes()
        assertTrue(bundleBytes.isNotEmpty())

        assertEquals(HttpStatusCode.NoContent, client.delete("/api/accounts/demo").status)

        val imported = client.post("/api/accounts/import") {
            contentType(ContentType.Application.Zip)
            setBody(bundleBytes)
        }
        val importedBody = imported.bodyAsText()
        assertEquals(HttpStatusCode.Created, imported.status, "import response: $importedBody")
        assertTrue(importedBody.contains("\"id\":\"demo\""), "import body: $importedBody")

        val conflicting = client.post("/api/accounts/import") {
            contentType(ContentType.Application.Zip)
            setBody(bundleBytes)
        }
        assertEquals(HttpStatusCode.BadRequest, conflicting.status)

        val forced = client.post("/api/accounts/import?force=true") {
            contentType(ContentType.Application.Zip)
            setBody(bundleBytes)
        }
        assertEquals(HttpStatusCode.Created, forced.status, "forced import: ${forced.bodyAsText()}")

        val garbage = client.post("/api/accounts/import") {
            contentType(ContentType.Application.Zip)
            setBody("not a zip".toByteArray())
        }
        assertEquals(HttpStatusCode.BadRequest, garbage.status)

        val list = client.get("/api/accounts").bodyAsText()
        assertTrue(list.contains("\"id\":\"demo\""), "list after import: $list")
    }

    @Test
    fun `account routes require the session token`() = testApplication {
        val root = temp.resolve("workspace")
        application {
            registerStudioRoutes(
                ProjectStore(root.resolve("projects")),
                authToken = "s3cret-token",
                accountStore = FileAccountStore(root),
            )
        }

        val token = "X-Studio-Token" to "s3cret-token"
        assertEquals(HttpStatusCode.OK, client.get("/api/health").status)
        assertEquals(HttpStatusCode.Unauthorized, client.get("/api/accounts").status)
        assertEquals(
            HttpStatusCode.Unauthorized,
            client.get("/api/accounts") { header("X-Studio-Token", "wrong") }.status,
        )
        assertEquals(
            HttpStatusCode.Unauthorized,
            client.post("/api/accounts") {
                contentType(ContentType.Application.Json)
                setBody(json.encodeToString(sampleBundle()))
            }.status,
        )
        assertEquals(HttpStatusCode.Unauthorized, client.get("/api/accounts/demo").status)
        assertEquals(
            HttpStatusCode.Unauthorized,
            client.put("/api/accounts/demo") {
                contentType(ContentType.Application.Json)
                setBody(json.encodeToString(sampleBundle()))
            }.status,
        )
        assertEquals(HttpStatusCode.Unauthorized, client.delete("/api/accounts/demo").status)
        assertEquals(HttpStatusCode.Unauthorized, client.post("/api/accounts/demo/validate").status)
        assertEquals(HttpStatusCode.Unauthorized, client.get("/api/accounts/demo/export").status)
        assertEquals(
            HttpStatusCode.Unauthorized,
            client.post("/api/accounts/import") {
                contentType(ContentType.Application.Zip)
                setBody(ByteArray(0))
            }.status,
        )

        assertEquals(
            HttpStatusCode.OK,
            client.get("/api/accounts") { header(token.first, token.second) }.status,
        )
    }
}
