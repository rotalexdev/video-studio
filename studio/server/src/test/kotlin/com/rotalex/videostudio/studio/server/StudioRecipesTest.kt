package com.rotalex.videostudio.studio.server

import com.rotalex.videostudio.core.accounts.FileAccountStore
import com.rotalex.videostudio.core.domain.VideoRecipe
import com.rotalex.videostudio.core.engine.recipe.RecipeStore
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.testing.testApplication
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class StudioRecipesTest {
    @TempDir
    lateinit var temp: Path

    private fun ApplicationTestBuilder.recipeApp(workspace: Path? = temp) {
        application {
            registerStudioRoutes(
                ProjectStore(temp.resolve("projects")),
                authToken = "secret",
                workspaceRoot = workspace,
                accountStore = workspace?.let { FileAccountStore(it) },
            )
        }
    }

    private fun recipe(
        account: String,
        slug: String,
        topic: String = "Tema",
    ): VideoRecipe =
        VideoRecipe(
            slug = slug,
            account = account,
            style = "concept-drop",
            topic = topic,
            engineVersion = "dev",
            createdAt = 1L,
        )

    private fun store(): RecipeStore = RecipeStore(temp.resolve("fabrica-guiones").resolve("salidas"))

    private fun writeRecipe(
        folder: String,
        value: VideoRecipe,
    ) {
        store().save(value, temp.resolve("fabrica-guiones").resolve("salidas").resolve(folder))
    }

    @Test
    fun `recipe routes require the session token`() {
        testApplication {
            recipeApp()

            assertEquals(HttpStatusCode.Unauthorized, client.get("/api/recipes").status)
            assertEquals(HttpStatusCode.Unauthorized, client.get("/api/recipes/demo").status)
        }
    }

    @Test
    fun `list answers stored recipes sorted by account and slug`() {
        testApplication {
            writeRecipe("pkg-2", recipe("cuenta2", "demo"))
            writeRecipe("pkg-1", recipe("cuenta1", "demo"))
            writeRecipe("pkg-0", recipe("cuenta1", "aaa"))
            recipeApp()

            val response = client.get("/api/recipes") { header(STUDIO_TOKEN_HEADER, "secret") }

            assertEquals(HttpStatusCode.OK, response.status)
            val body = response.bodyAsText()
            val first = body.indexOf("\"slug\":\"aaa\"")
            val second = body.indexOf("\"slug\":\"demo\"")
            assertTrue(first in 0 until second, "recipes must be sorted: $body")
        }
    }

    @Test
    fun `show disambiguates by account and answers honest 404`() {
        testApplication {
            writeRecipe("pkg-1", recipe("cuenta1", "demo", topic = "Tema uno"))
            writeRecipe("pkg-2", recipe("cuenta2", "demo", topic = "Tema dos"))
            recipeApp()

            val ambiguous = client.get("/api/recipes/demo") { header(STUDIO_TOKEN_HEADER, "secret") }
            assertEquals(HttpStatusCode.Conflict, ambiguous.status)
            assertTrue(ambiguous.bodyAsText().contains("specify account"), "ambiguous body")

            val shown =
                client.get("/api/recipes/demo?account=cuenta2") {
                    header(STUDIO_TOKEN_HEADER, "secret")
                }
            assertEquals(HttpStatusCode.OK, shown.status)
            assertTrue(shown.bodyAsText().contains("Tema dos"), "account filter body")

            val missing =
                client.get("/api/recipes/no-existe") {
                    header(STUDIO_TOKEN_HEADER, "secret")
                }
            assertEquals(HttpStatusCode.NotFound, missing.status)
            assertTrue(missing.bodyAsText().contains("no-existe"), "404 body")
        }
    }

    @Test
    fun `corrupt stored recipe answers 500 never a fabricated recipe`() {
        testApplication {
            val dir = temp.resolve("fabrica-guiones").resolve("salidas").resolve("broken")
            Files.createDirectories(dir)
            Files.writeString(dir.resolve("recipe.json"), "not json")
            recipeApp()

            val listed = client.get("/api/recipes") { header(STUDIO_TOKEN_HEADER, "secret") }
            assertEquals(HttpStatusCode.InternalServerError, listed.status)
            assertTrue(listed.bodyAsText().contains("recipe store is unreadable"), "list body")

            val shown = client.get("/api/recipes/demo") { header(STUDIO_TOKEN_HEADER, "secret") }
            assertEquals(HttpStatusCode.InternalServerError, shown.status)
        }
    }

    @Test
    fun `recipe routes stay unregistered without a workspace`() {
        testApplication {
            recipeApp(workspace = null)

            val response = client.get("/api/recipes") { header(STUDIO_TOKEN_HEADER, "secret") }
            assertEquals(HttpStatusCode.NotFound, response.status)
        }
    }
}
