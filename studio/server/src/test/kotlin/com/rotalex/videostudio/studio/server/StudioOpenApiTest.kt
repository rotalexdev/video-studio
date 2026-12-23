package com.rotalex.videostudio.studio.server

import com.rotalex.videostudio.core.accounts.FileAccountStore
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.Application
import io.ktor.server.routing.CompositeRouteSelector
import io.ktor.server.routing.HttpMethodRouteSelector
import io.ktor.server.routing.RouteSelector
import io.ktor.server.routing.RoutingNode
import io.ktor.server.routing.getAllRoutes
import io.ktor.server.routing.path
import io.ktor.server.routing.routingRoot
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.testing.testApplication
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class StudioOpenApiTest {
    @TempDir
    lateinit var temp: Path

    private val services = mutableListOf<JobService>()

    @AfterEach
    fun stopServices() {
        services.forEach { it.close() }
        services.clear()
    }

    private class QuickRunner : RenderRunner {
        override fun run(
            spec: RenderSpec,
            packageDir: Path,
            onProgress: (Double, String) -> Unit,
        ): List<String> {
            Files.createDirectories(packageDir)
            return emptyList()
        }
    }

    private fun selectorParts(selector: RouteSelector?): List<RouteSelector> =
        when (selector) {
            null -> emptyList()
            is CompositeRouteSelector -> selector.subSelectors().flatMap { selectorParts(it) }
            else -> listOf(selector)
        }

    @Suppress("UnreachableCode") // detekt false positive in routing-tree walks
    private fun collectRoutes(root: RoutingNode): Set<Pair<String, String>> =
        root
            .getAllRoutes()
            .mapNotNull { node ->
                val method =
                    generateSequence(node) { it.parent }
                        .flatMap { ancestor -> selectorParts(ancestor.selector) }
                        .filterIsInstance<HttpMethodRouteSelector>()
                        .firstOrNull()
                        ?.method
                        ?.value
                        ?.uppercase()
                        ?: return@mapNotNull null
                // Ktor's RoutePathFormat renders tailcards as {...} without the
                // parameter name; the spec keeps the real {path...} name.
                val path = node.path.replace("{...}", "{path...}")
                if (path.startsWith("/api/")) method to path else null
            }.toSet()

    private fun ApplicationTestBuilder.fullApp(options: StudioRouteOptions = StudioRouteOptions()) {
        val assets = temp.resolve("dist")
        Files.createDirectories(assets)
        Files.writeString(assets.resolve("index.html"), "<html>shell</html>")
        val jobs = JobService(temp, QuickRunner(), pollMillis = 5)
        services += jobs
        application {
            registerStudioRoutes(
                ProjectStore(temp.resolve("projects")),
                authToken = "secret",
                assetsDir = assets,
                jobs = jobs,
                workspaceRoot = temp,
                accountStore = FileAccountStore(temp),
                options = options,
            )
        }
    }

    @Test
    fun `generated spec matches the real routing tree in both directions`() {
        var capturedApp: Application? = null
        testApplication {
            val assets = temp.resolve("dist")
            Files.createDirectories(assets)
            Files.writeString(assets.resolve("index.html"), "<html>shell</html>")
            val jobs = JobService(temp, QuickRunner(), pollMillis = 5)
            services += jobs
            application {
                capturedApp = this
                registerStudioRoutes(
                    ProjectStore(temp.resolve("projects")),
                    authToken = "secret",
                    assetsDir = assets,
                    jobs = jobs,
                    workspaceRoot = temp,
                    accountStore = FileAccountStore(temp),
                )
            }
            assertEquals(
                HttpStatusCode.OK,
                client.get("/api/health") { header(STUDIO_TOKEN_HEADER, "secret") }.status,
            )
            val apiRoutes = collectRoutes(assertNotNull(capturedApp).routingRoot)

            val response =
                client.get("/api/openapi.json") {
                    header(STUDIO_TOKEN_HEADER, "secret")
                }
            assertEquals(HttpStatusCode.OK, response.status)
            val spec = Json.parseToJsonElement(response.bodyAsText()).jsonObject
            assertEquals("3.1.0", spec["openapi"]?.jsonPrimitive?.contentOrNull)
            assertTrue(
                spec["info"]
                    ?.jsonObject
                    ?.get("title")
                    ?.jsonPrimitive
                    ?.contentOrNull
                    .orEmpty()
                    .contains("video-studio"),
                "info title",
            )

            val paths = spec.getValue("paths").jsonObject
            val specRoutes =
                paths
                    .flatMap { (path, methods) ->
                        methods.jsonObject.keys.map { method -> method.uppercase() to path }
                    }.toSet()
            val missing = apiRoutes - specRoutes
            val extra = specRoutes - apiRoutes
            assertTrue(missing.isEmpty() && extra.isEmpty(), "missing from spec: $missing; not routed: $extra")

            assertEveryOperationDocumented(paths)
        }
    }

    private fun assertEveryOperationDocumented(paths: Map<String, kotlinx.serialization.json.JsonElement>) {
        for ((path, methods) in paths) {
            for ((method, operation) in methods.jsonObject) {
                val op = operation.jsonObject
                val summary = op["summary"]?.jsonPrimitive?.contentOrNull.orEmpty()
                assertTrue(summary.isNotBlank(), "missing summary for $method $path")
                val responses = op["responses"]?.jsonObject
                assertTrue(!responses.isNullOrEmpty(), "missing responses for $method $path")
            }
        }
    }

    @Test
    fun `spec route requires the session token`() {
        testApplication {
            fullApp()

            assertEquals(HttpStatusCode.Unauthorized, client.get("/api/openapi.json").status)
            assertEquals(
                HttpStatusCode.Unauthorized,
                client.get("/api/openapi.json") { header(STUDIO_TOKEN_HEADER, "wrong") }.status,
            )
        }
    }

    @Test
    fun `rate limit applies to the spec route`() {
        testApplication {
            fullApp(
                options =
                    StudioRouteOptions(
                        rateLimit =
                            RateLimitConfig(
                                perIpPerMinute = 1,
                                perTokenPerMinute = 100,
                                failedAuthPerMinute = 100,
                            ),
                    ),
            )

            val first = client.get("/api/openapi.json") { header(STUDIO_TOKEN_HEADER, "secret") }
            assertEquals(HttpStatusCode.OK, first.status)
            val second = client.get("/api/openapi.json") { header(STUDIO_TOKEN_HEADER, "secret") }
            assertEquals(HttpStatusCode.TooManyRequests, second.status)
        }
    }

    @Test
    fun `spot schemas match their DTO fields`() {
        testApplication {
            fullApp()
            val response =
                client.get("/api/openapi.json") {
                    header(STUDIO_TOKEN_HEADER, "secret")
                }
            assertEquals(HttpStatusCode.OK, response.status)
            val spec = Json.parseToJsonElement(response.bodyAsText()).jsonObject
            val schemas =
                spec
                    .getValue("components")
                    .jsonObject
                    .getValue("schemas")
                    .jsonObject

            fun propertyNames(schemaName: String): Set<String> {
                val properties =
                    schemas
                        .getValue(schemaName)
                        .jsonObject
                        .getValue("properties")
                        .jsonObject
                return properties.keys
            }

            assertEquals(setOf("stages", "strict", "resume"), propertyNames("PipelineRunRequest"))
            assertEquals(
                setOf("scripts", "nuevo", "warningThreshold", "clashThreshold"),
                propertyNames("ScriptCollisionRequest"),
            )
            assertEquals(
                setOf(
                    "text",
                    "voiceId",
                    "voice",
                    "provider",
                    "model",
                    "baseUrl",
                    "family",
                    "modelPath",
                    "apiKeyEnv",
                    "speed",
                    "seed",
                    "format",
                    "sampleRate",
                ),
                propertyNames("TtsApiRequest"),
            )
            assertEquals(setOf("error"), propertyNames("ApiError"))
        }
    }
}
