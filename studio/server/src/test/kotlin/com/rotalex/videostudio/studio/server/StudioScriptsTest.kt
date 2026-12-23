package com.rotalex.videostudio.studio.server

import com.rotalex.videostudio.core.accounts.FileAccountStore
import io.ktor.client.HttpClient
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.testing.testApplication
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class StudioScriptsTest {
    @TempDir
    lateinit var temp: Path

    private fun ApplicationTestBuilder.scriptApp(
        workspace: Path? = temp,
        token: String? = "secret",
        options: StudioRouteOptions = StudioRouteOptions(),
    ) {
        application {
            registerStudioRoutes(
                ProjectStore(temp.resolve("projects")),
                authToken = token,
                workspaceRoot = workspace,
                accountStore = workspace?.let { FileAccountStore(it) },
                options = options,
            )
        }
    }

    @Suppress("RedundantSuspendModifier") // exercises the suspend client API
    private suspend fun HttpClient.postJson(
        path: String,
        body: String,
        token: String? = "secret",
    ) = post(path) {
        if (token != null) header(STUDIO_TOKEN_HEADER, token)
        contentType(ContentType.Application.Json)
        setBody(body)
    }

    private val testJson = Json { encodeDefaults = true }

    private fun scriptYaml(
        estilo: String = "concept-drop",
        cuenta: String = "riqueza_mental",
        tema: String = "Atención",
        hookVoice: String = "Carga cognitiva: lo que procesa tu cabeza hoy.",
        secondVoice: String =
            "La industria vende capacidad sin parar un segundo. " +
                "Pero tu problema casi nunca es capacidad: es carga diaria.",
    ): String =
        """
        estilo: $estilo
        cuenta: $cuenta
        duracion: 30
        voz_wpm: 155
        tema: $tema
        beats:
          - id: definicion
            rol: definicion
            t_in: 0
            t_out: 3
            on_screen: narrative/definition-card
            voz: "$hookVoice"
            broll_cue: archive
          - id: porque
            rol: porque
            t_in: 3
            t_out: 12
            on_screen: text/keyword-pop
            voz: "$secondVoice"
          - id: aplicacion
            rol: aplicacion
            t_in: 12
            t_out: 20
            on_screen: text/typewriter
            voz: "Antes de sumar un hábito, restale una decisión. Elegí hoy a qué hora te sentás mañana temprano."
          - id: eco
            rol: eco
            t_in: 20
            t_out: 25
            on_screen: text/quote-card
            voz: "No necesitás más disciplina para sostener un cambio. Necesitás menos carga mental cada día."
          - id: cta
            rol: cta
            t_in: 25
            t_out: 30
            on_screen: host/follow-cta
            voz: "Si esto te sirvió, seguí la cuenta: un concepto por día."
        """.trimIndent()

    private fun minimalYaml(
        cuenta: String = "riqueza_mental",
        tema: String = "Tema",
        voice: String = "Una voz de ejemplo para probar.",
    ): String =
        """
        estilo: concept-drop
        cuenta: $cuenta
        duracion: 30
        tema: $tema
        beats:
          - id: definicion
            rol: definicion
            t_in: 0
            t_out: 3
            on_screen: narrative/definition-card
            voz: "$voice"
            broll_cue: archive
        """.trimIndent()

    private fun treeSnapshot(root: Path): Map<String, Long> {
        if (!Files.exists(root)) return emptyMap()
        return Files.walk(root).use { stream ->
            stream
                .filter { Files.isRegularFile(it) }
                .sorted()
                .toList()
                .associate { root.relativize(it).toString() to Files.size(it) }
        }
    }

    private fun writeLegacyAccounts(vararg ids: String) {
        val fabrica = temp.resolve("fabrica-guiones")
        Files.createDirectories(fabrica)
        val entries = ids.joinToString("\n") { "  - id: $it" }
        Files.writeString(fabrica.resolve("cuentas.yml"), "cuentas:\n$entries\n")
    }

    @Test
    fun `every script route requires the session token`() {
        testApplication {
            scriptApp()
            val validateBody = testJson.encodeToString(ScriptValidateRequest(scriptYaml()))
            val setBody =
                testJson.encodeToString(
                    ScriptSetRequest(listOf(NamedScriptInput("guion-a.yaml", scriptYaml()))),
                )
            val collisionBody =
                testJson.encodeToString(
                    ScriptCollisionRequest(listOf(NamedScriptInput("guion-a.yaml", scriptYaml()))),
                )

            assertEquals(
                HttpStatusCode.Unauthorized,
                client.postJson("/api/scripts/validate", validateBody, token = null).status,
            )
            assertEquals(
                HttpStatusCode.Unauthorized,
                client.postJson("/api/scripts/lint", setBody, token = null).status,
            )
            assertEquals(
                HttpStatusCode.Unauthorized,
                client.postJson("/api/scripts/ab", setBody, token = null).status,
            )
            assertEquals(
                HttpStatusCode.Unauthorized,
                client.postJson("/api/scripts/adapt", setBody, token = null).status,
            )
            assertEquals(
                HttpStatusCode.Unauthorized,
                client.postJson("/api/scripts/collision", collisionBody, token = null).status,
            )
            assertEquals(
                HttpStatusCode.Unauthorized,
                client.postJson("/api/scripts/validate", validateBody, token = "wrong").status,
            )
        }
    }

    @Test
    fun `validate answers ok and failing checks as data with 200`() {
        testApplication {
            scriptApp()
            val ok =
                client.postJson(
                    "/api/scripts/validate",
                    testJson.encodeToString(ScriptValidateRequest(scriptYaml())),
                )
            assertEquals(HttpStatusCode.OK, ok.status)
            assertTrue(ok.bodyAsText().contains("\"ok\":true"), "ok body")

            val failing =
                client.postJson(
                    "/api/scripts/validate",
                    testJson.encodeToString(ScriptValidateRequest(scriptYaml(estilo = "nope"))),
                )
            assertEquals(HttpStatusCode.OK, failing.status)
            val failingBody = failing.bodyAsText()
            assertTrue(failingBody.contains("\"ok\":false"), failingBody)
            assertTrue(failingBody.contains("\"estilo\""), failingBody)
        }
    }

    @Test
    fun `malformed script and unknown fields answer 400`() {
        testApplication {
            scriptApp()
            val malformed =
                client.postJson(
                    "/api/scripts/validate",
                    testJson.encodeToString(ScriptValidateRequest("estilo: [unclosed")),
                )
            assertEquals(HttpStatusCode.BadRequest, malformed.status)
            assertTrue(malformed.bodyAsText().contains("invalid script at content"), "malformed body")

            val unknown =
                client.postJson(
                    "/api/scripts/validate",
                    """{"content":"estilo: concept-drop","bogus":1}""",
                )
            assertEquals(HttpStatusCode.BadRequest, unknown.status)
            assertTrue(unknown.bodyAsText().contains("malformed request"), "unknown field body")

            val blank =
                client.postJson(
                    "/api/scripts/validate",
                    testJson.encodeToString(ScriptValidateRequest("  ")),
                )
            assertEquals(HttpStatusCode.BadRequest, blank.status)
            assertTrue(blank.bodyAsText().contains("content must not be blank"), "blank body")
        }
    }

    @Test
    fun `oversized body answers 413`() {
        testApplication {
            scriptApp()
            val huge = "a".repeat(1_100_000)
            val response =
                client.postJson(
                    "/api/scripts/validate",
                    testJson.encodeToString(ScriptValidateRequest(huge)),
                )
            assertEquals(HttpStatusCode.PayloadTooLarge, response.status)
        }
    }

    @Test
    fun `lint reports blocking findings from the bundled word list`() {
        testApplication {
            scriptApp()
            val body =
                testJson.encodeToString(
                    ScriptSetRequest(
                        listOf(
                            NamedScriptInput(
                                "guion-demo.yaml",
                                minimalYaml(voice = "Esto es dinero facil y rápido."),
                            ),
                        ),
                    ),
                )
            val response = client.postJson("/api/scripts/lint", body)

            assertEquals(HttpStatusCode.OK, response.status)
            val text = response.bodyAsText()
            assertTrue(text.contains("\"severity\":\"blocking\""), text)
            assertTrue(text.contains("dinero facil"), text)
        }
    }

    @Test
    fun `ab and adapt answer reports and write no files`() {
        testApplication {
            writeLegacyAccounts("riqueza_mental", "estoico_diario")
            scriptApp()
            val before = treeSnapshot(temp)

            val abBody =
                testJson.encodeToString(
                    ScriptSetRequest(
                        listOf(
                            NamedScriptInput("guion-a.yaml", scriptYaml()),
                            NamedScriptInput(
                                "guion-b.yaml",
                                scriptYaml(hookVoice = "Menos carga mental cada día sin excepciones."),
                            ),
                        ),
                    ),
                )
            val ab = client.postJson("/api/scripts/ab", abBody)
            assertEquals(HttpStatusCode.OK, ab.status)
            val abText = ab.bodyAsText()
            assertTrue(abText.contains("\"experiments\":["), abText)
            assertTrue(abText.contains("\"totalVariants\":2"), abText)

            val adaptBody =
                testJson.encodeToString(
                    ScriptSetRequest(listOf(NamedScriptInput("guion-a.yaml", scriptYaml()))),
                )
            val adapt = client.postJson("/api/scripts/adapt", adaptBody)
            assertEquals(HttpStatusCode.OK, adapt.status)
            val adaptText = adapt.bodyAsText()
            assertTrue(adaptText.contains("\"pairs\":1"), adaptText)
            assertTrue(adaptText.contains("estoico_diario"), adaptText)

            assertEquals(before, treeSnapshot(temp), "script endpoints must not write files")
        }
    }

    @Test
    fun `traversal account id answers 400 on ab`() {
        testApplication {
            scriptApp()
            val body =
                testJson.encodeToString(
                    ScriptSetRequest(listOf(NamedScriptInput("guion-a.yaml", scriptYaml(cuenta = "../evil")))),
                )
            val response = client.postJson("/api/scripts/ab", body)

            assertEquals(HttpStatusCode.BadRequest, response.status)
            assertTrue(response.bodyAsText().contains("account is not a valid account id"), "traversal body")
        }
    }

    @Test
    fun `collision reports clashes and stays silent on disjoint scripts`() {
        testApplication {
            scriptApp()
            val clashBody =
                testJson.encodeToString(
                    ScriptCollisionRequest(
                        listOf(
                            NamedScriptInput("guion-a.yaml", scriptYaml()),
                            NamedScriptInput("guion-b.yaml", scriptYaml()),
                        ),
                    ),
                )
            val clash = client.postJson("/api/scripts/collision", clashBody)
            assertEquals(HttpStatusCode.OK, clash.status)
            val clashText = clash.bodyAsText()
            assertTrue(clashText.contains("\"clashes\":[{\""), clashText)

            val calmBody =
                testJson.encodeToString(
                    ScriptCollisionRequest(
                        listOf(
                            NamedScriptInput(
                                "guion-a.yaml",
                                minimalYaml(tema = "cocina", voice = "Hervir la pasta con sal gruesa."),
                            ),
                            NamedScriptInput(
                                "guion-b.yaml",
                                minimalYaml(
                                    tema = "astronomia",
                                    voice = "Los telescopios espaciales miran galaxias lejanas.",
                                ),
                            ),
                        ),
                    ),
                )
            val calm = client.postJson("/api/scripts/collision", calmBody)
            assertEquals(HttpStatusCode.OK, calm.status)
            assertTrue(calm.bodyAsText().contains("\"clashes\":[]"), "disjoint scripts must not clash")
        }
    }

    @Test
    fun `empty set duplicate names and bad thresholds answer 400`() {
        testApplication {
            scriptApp()
            val empty =
                client.postJson(
                    "/api/scripts/lint",
                    testJson.encodeToString(ScriptSetRequest(emptyList())),
                )
            assertEquals(HttpStatusCode.BadRequest, empty.status)
            assertTrue(empty.bodyAsText().contains("scripts must not be empty"), "empty body")

            val duplicate =
                client.postJson(
                    "/api/scripts/lint",
                    testJson.encodeToString(
                        ScriptSetRequest(
                            listOf(
                                NamedScriptInput("guion-a.yaml", minimalYaml()),
                                NamedScriptInput("guion-a.yaml", minimalYaml()),
                            ),
                        ),
                    ),
                )
            assertEquals(HttpStatusCode.BadRequest, duplicate.status)
            assertTrue(duplicate.bodyAsText().contains("duplicate script name"), "duplicate body")

            val thresholds =
                client.postJson(
                    "/api/scripts/collision",
                    testJson.encodeToString(
                        ScriptCollisionRequest(
                            scripts = listOf(NamedScriptInput("guion-a.yaml", minimalYaml())),
                            warningThreshold = 0.9,
                            clashThreshold = 0.1,
                        ),
                    ),
                )
            assertEquals(HttpStatusCode.BadRequest, thresholds.status)
            assertTrue(thresholds.bodyAsText().contains("warningThreshold"), "threshold body")
        }
    }

    @Test
    fun `stateless routes work without a workspace while ab and adapt stay unregistered`() {
        testApplication {
            scriptApp(workspace = null)
            val validate =
                client.postJson(
                    "/api/scripts/validate",
                    testJson.encodeToString(ScriptValidateRequest(scriptYaml())),
                )
            assertEquals(HttpStatusCode.OK, validate.status)

            val setBody =
                testJson.encodeToString(
                    ScriptSetRequest(listOf(NamedScriptInput("guion-a.yaml", scriptYaml()))),
                )
            assertEquals(HttpStatusCode.NotFound, client.postJson("/api/scripts/ab", setBody).status)
            assertEquals(HttpStatusCode.NotFound, client.postJson("/api/scripts/adapt", setBody).status)
        }
    }

    @Test
    fun `rate limit applies to script routes`() {
        testApplication {
            scriptApp(
                options =
                    StudioRouteOptions(
                        rateLimit =
                            RateLimitConfig(
                                perIpPerMinute = 2,
                                perTokenPerMinute = 100,
                                failedAuthPerMinute = 100,
                            ),
                    ),
            )
            val body = testJson.encodeToString(ScriptValidateRequest(scriptYaml()))
            assertEquals(HttpStatusCode.OK, client.postJson("/api/scripts/validate", body).status)
            assertEquals(HttpStatusCode.OK, client.postJson("/api/scripts/validate", body).status)
            assertEquals(HttpStatusCode.TooManyRequests, client.postJson("/api/scripts/validate", body).status)
        }
    }
}
