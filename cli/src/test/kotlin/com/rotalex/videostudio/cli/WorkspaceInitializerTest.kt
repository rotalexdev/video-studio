package com.rotalex.videostudio.cli

import com.rotalex.videostudio.core.accounts.FileAccountStore
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

class WorkspaceInitializerTest {
    @TempDir
    lateinit var temp: Path

    @Test
    fun `creates an empty workspace`() {
        val root = temp.resolve("workspace")

        val result = WorkspaceInitializer.initialize(root, legacy = null, force = false)

        assertEquals(root.toAbsolutePath().normalize(), result.root)
        assertFalse(result.alreadyInitialized)
        assertTrue(result.accounts.isEmpty())
        assertTrue(Files.isDirectory(root.resolve("accounts")))
        assertTrue(FileAccountStore(root).list().isEmpty())
    }

    @Test
    fun `imports the legacy payload`() {
        val payload = writeLegacy(temp.resolve("payload"))
        val root = temp.resolve("workspace")

        val result = WorkspaceInitializer.initialize(root, legacy = payload, force = false)

        assertFalse(result.alreadyInitialized)
        assertEquals(listOf("legacy_account"), result.accounts.map { it.account.id })
        assertTrue(result.warnings.any { it.contains("bio_por_cuenta") })

        val bundle = assertNotNull(FileAccountStore(root).get("legacy_account"))
        assertEquals("legacy", bundle.bible.name)
        assertEquals("legacy-series", bundle.series.single().id)
    }

    @Test
    fun `requires force when accounts already exist`() {
        val payload = writeLegacy(temp.resolve("payload"))
        val root = temp.resolve("workspace")
        WorkspaceInitializer.initialize(root, legacy = payload, force = false)

        assertFailsWith<IllegalArgumentException> {
            WorkspaceInitializer.initialize(root, legacy = payload, force = false)
        }

        val forced = WorkspaceInitializer.initialize(root, legacy = payload, force = true)
        assertEquals(1, forced.accounts.size)
        assertEquals(1, FileAccountStore(root).list().size)
    }

    @Test
    fun `invalid legacy payload writes nothing`() {
        val payload = temp.resolve("payload")
        Files.createDirectories(payload)
        Files.writeString(payload.resolve("cuentas.yml"), legacyAccounts())
        val root = temp.resolve("workspace")

        assertFailsWith<IllegalArgumentException> {
            WorkspaceInitializer.initialize(root, legacy = payload, force = false)
        }

        assertTrue(Files.isDirectory(root.resolve("accounts")))
        assertTrue(FileAccountStore(root).list().isEmpty())
    }

    @Test
    fun `reports an already initialized workspace`() {
        val root = temp.resolve("workspace")
        WorkspaceInitializer.initialize(root, legacy = null, force = false)

        val result = WorkspaceInitializer.initialize(root, legacy = null, force = false)

        assertTrue(result.alreadyInitialized)
        assertTrue(result.accounts.isEmpty())
    }

    private fun writeLegacy(dir: Path): Path {
        Files.createDirectories(dir.resolve("biblias"))
        Files.createDirectories(dir.resolve("series"))
        Files.writeString(dir.resolve("cuentas.yml"), legacyAccounts())
        Files.writeString(dir.resolve("biblias/legacy_account.yml"), legacyBible())
        Files.writeString(dir.resolve("series/legacy_account.yml"), legacySeries())
        return dir
    }

    private fun legacyAccounts(): String = """
        cuentas:
          - id: legacy_account
            seed: "#123456"
            variant: vibrant
            voz: em_alex
            personalidad: direct
            receta:
              nombre: legacy
              tema: { contrast: 0, dark: false }
              retiming: { gap_s: 0.33, hook_plus_s: 0.6, cta_plus_s: 0.9 }
              apilar:
                - { en: dato, card: emphasis/spotlight-dim, params: { radius: 0.55 } }
              banda: { estilo: percusion, gain_db: -18, duck_db: -4, sfx_db: -12, sfx: [hook] }
        publicacion_por_cuenta:
          legacy_account:
            horario: "07:30"
            tono_caption: "direct"
            hashtags: [legacy]
        bio_por_cuenta:
          legacy_account:
            handle: "legacy"
            bio: "bio"
            oferta: "offer"
    """.trimIndent()

    private fun legacyBible(): String = """
        cuenta: legacy_account
        nombre: legacy
        tono: direct
        tratamiento: voseo
        max_palabras: 18
        promedio_max: 12
        vocab_preferido: [structure]
        vocab_evitado: [luck]
        frases_prohibidas: [hello]
        cta_patrones: [apply]
        datos_con_numero: true
        exigir_origen_numeros: false
        notas: "note"
    """.trimIndent()

    private fun legacySeries(): String = """
        cuenta: legacy_account
        id: legacy-series
        nombre: Legacy series
        premisa: Each episode.
        episodios:
          - n: 1
            tema: First
            angulo: The myth
            guion_slug: first
            estilo_sugerido: method-steps
    """.trimIndent()
}
