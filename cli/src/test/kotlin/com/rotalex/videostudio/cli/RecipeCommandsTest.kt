package com.rotalex.videostudio.cli

import com.github.ajalt.clikt.testing.test
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class RecipeCommandsTest {
    @TempDir
    lateinit var temp: Path

    private fun writeWorkspace(manifestAccount: String = "riqueza_mental") {
        val guiones = temp.resolve("fabrica-guiones").resolve("guiones")
        Files.createDirectories(guiones)
        val yaml =
            """
            estilo: concept-drop
            cuenta: riqueza_mental
            duracion: 30
            tema: Atención
            beats:
              - id: definicion
                rol: definicion
                t_in: 0
                t_out: 3
                on_screen: narrative/definition-card
                voz: "Carga cognitiva: lo que procesa tu cabeza hoy."
                broll_cue: archive
            """.trimIndent()
        Files.writeString(guiones.resolve("guion-demo_riqueza_mental.yaml"), yaml)
        val pkg = temp.resolve("fabrica-guiones").resolve("salidas").resolve("demo-folder")
        Files.createDirectories(pkg)
        val manifest =
            """
            {
              "guion": {
                "sha256": "abc123",
                "file": "guion-demo_riqueza_mental.yaml",
                "cuenta": "$manifestAccount"
              },
              "voz": {"vozId": "voz-1", "wpm_est": 155.0, "speed": 1.1},
              "timeline": {"duracion_s": 30.0},
              "posters": []
            }
            """.trimIndent()
        Files.writeString(pkg.resolve("manifest.json"), manifest)
    }

    @Test
    fun `build writes recipe next to the manifest`() {
        writeWorkspace()
        val result = RecipeBuildCommand({ temp }).test("demo-folder")

        assertEquals(0, result.statusCode)
        assertTrue(result.stdout.contains("[ok] recipe built"), result.stdout)
        val recipeFile =
            temp
                .resolve("fabrica-guiones")
                .resolve("salidas")
                .resolve("demo-folder")
                .resolve("recipe.json")
        assertTrue(Files.isRegularFile(recipeFile), "recipe.json must exist")
        val body = Files.readString(recipeFile)
        assertTrue(body.contains("\"slug\": \"demo-folder\""), body)
        assertTrue(body.contains("\"account\": \"riqueza_mental\""), body)
        assertTrue(body.contains("Carga cognitiva"), body)
    }

    @Test
    fun `build all with json reports the built recipe`() {
        writeWorkspace()
        val result = RecipeBuildCommand({ temp }).test("--all --json")

        assertEquals(0, result.statusCode)
        assertTrue(result.stdout.contains("\"built\": ["), result.stdout)
        assertTrue(result.stdout.contains("\"slug\": \"demo-folder\""), result.stdout)
    }

    @Test
    fun `build gate exits 1 when script and manifest conflict`() {
        writeWorkspace(manifestAccount = "otra_cuenta")
        val result = RecipeBuildCommand({ temp }).test("demo-folder --gate")

        assertEquals(1, result.statusCode)
    }

    @Test
    fun `show prints the stored recipe and missing slug exits 5`() {
        writeWorkspace()
        assertEquals(0, RecipeBuildCommand({ temp }).test("demo-folder").statusCode)

        val shown = RecipeShowCommand({ temp }).test("demo-folder --json")
        assertEquals(0, shown.statusCode)
        assertTrue(shown.stdout.contains("\"slug\": \"demo-folder\""), shown.stdout)

        val missing = RecipeShowCommand({ temp }).test("no-existe")
        assertEquals(5, missing.statusCode)
    }

    @Test
    fun `list shows stored recipes and the empty guidance`() {
        val empty = RecipeListCommand({ temp }).test("")
        assertEquals(0, empty.statusCode)
        assertTrue(empty.stdout.contains("No recipes stored"), empty.stdout)

        writeWorkspace()
        assertEquals(0, RecipeBuildCommand({ temp }).test("demo-folder").statusCode)
        val listed = RecipeListCommand({ temp }).test("--json")
        assertEquals(0, listed.statusCode)
        assertTrue(listed.stdout.contains("riqueza_mental/demo-folder"), listed.stdout)
    }
}
