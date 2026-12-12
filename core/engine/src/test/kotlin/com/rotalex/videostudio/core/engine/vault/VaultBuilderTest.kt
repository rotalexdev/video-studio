package com.rotalex.videostudio.core.engine.vault

import com.rotalex.videostudio.core.domain.Beat
import com.rotalex.videostudio.core.domain.Script
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class VaultBuilderTest {

    private val builder = VaultBuilder()

    private fun script(
        slug: String,
        account: String,
        hook: String,
        cta: String? = null,
        extraVoice: String = "",
    ): VaultScriptInput {
        val beats = mutableListOf(
            Beat(id = "b1", role = "hook", tIn = 0.0, tOut = 2.0, voice = hook),
        )
        if (extraVoice.isNotEmpty()) {
            beats += Beat(id = "b2", role = "dato", tIn = 2.0, tOut = 5.0, voice = extraVoice)
        }
        if (cta != null) {
            beats += Beat(id = "cta", role = "cta", tIn = 5.0, tOut = 7.0, voice = cta)
        }
        return VaultScriptInput(
            slug = slug,
            account = account,
            script = Script(
                style = "story-turn",
                account = account,
                topic = "tema",
                beats = beats,
            ),
        )
    }

    private fun sampleScripts() = listOf(
        script("uno-acc-a", "acc-a", hook = "hook compartido aqui", cta = "guardalo ahora"),
        script("dos-acc-a", "acc-a", hook = "hook compartido aqui", cta = "guarda este video", extraVoice = "el 90% de las personas falla? Otro dato sin numero."),
        script("tres-acc-b", "acc-b", hook = "hook de otra cuenta"),
    )

    @Test
    fun `build extracts hook cta and claim pieces with sources`() {
        val (items, findings) = builder.build(sampleScripts(), manualText = null)

        assertTrue(findings.isEmpty(), findings.toString())
        val shared = items.single { it.text == "hook compartido aqui" }
        assertEquals("hook", shared.type)
        assertEquals("acc-a", shared.account)
        assertEquals(listOf("uno-acc-a", "dos-acc-a"), shared.sources.map { it.slug })
        assertEquals("REUSED" to listOf("uno-acc-a", "dos-acc-a"), builder.usageState(shared))

        val claim = items.single { it.type == "frase" }
        assertEquals("el 90% de las personas falla", claim.text)

        val cta = items.single { it.text == "guardalo ahora" }
        assertEquals("cta", cta.type)
        assertEquals("in-use" to listOf("uno-acc-a"), builder.usageState(cta))
    }

    @Test
    fun `manual entries merge sources and allow reuse`() {
        val manual = """
            - cuenta: acc-a
              tipo: hook
              texto: "hook compartido aqui"
              slug_origen: manual
              permitir_reuso: true
            - cuenta: acc-a
              tipo: frase
              texto: "frase ganadora manual"
        """.trimIndent()

        val (items, findings) = builder.build(sampleScripts(), manual)

        assertTrue(findings.isEmpty(), findings.toString())
        val shared = items.single { it.text == "hook compartido aqui" }
        assertTrue(shared.allowReuse)
        assertEquals(3, shared.sources.size)
        assertEquals("manual", shared.sources.last().origin)

        val manualOnly = items.single { it.text == "frase ganadora manual" }
        assertEquals("manual-only" to emptyList<String>(), builder.usageState(manualOnly))
    }

    @Test
    fun `manual structural errors fail B1 and B2`() {
        val (badYamlItems, badYamlFindings) = builder.build(sampleScripts(), "cuenta: [roto")
        assertTrue(badYamlItems.isNotEmpty()) // auto pieces still build
        assertEquals(listOf("B1-manual-parse"), badYamlFindings.map { it.rule })

        val (_, notListFindings) = builder.build(sampleScripts(), "cuenta: acc-a\n")
        assertEquals(listOf("B1-manual-lista"), notListFindings.map { it.rule })

        val malformed = """
            - just a string
            - cuenta: acc-a
              tipo: desconocido
            - tipo: hook
              texto: sin cuenta
        """.trimIndent()
        val (entries, findings) = builder.parseManual(malformed)

        assertTrue(entries.isEmpty(), entries.toString())
        assertEquals(
            listOf("B2-entrada", "B2-entrada", "B2-entrada", "B2-entrada"),
            findings.map { it.rule },
        )
        assertTrue(findings[0].detail.contains("not a mapping"), findings[0].detail)
        assertTrue(findings[1].detail.contains("missing \"texto\""), findings[1].detail)
        assertTrue(findings[2].detail.contains("not in"), findings[2].detail)
        assertTrue(findings[3].detail.contains("missing \"cuenta\""), findings[3].detail)
    }

    @Test
    fun `plan warns reused pieces without reuse permission`() {
        val (items, _) = builder.build(sampleScripts(), manualText = null)

        val (lines, findings) = builder.plan(
            accounts = listOf("acc-a", "acc-b", "acc-c"),
            items = items,
            manualFindings = emptyList(),
            scriptCount = 3,
        )

        assertTrue(lines.any { it.contains("## acc-a") }, lines.toString())
        assertTrue(lines.any { it.contains("(no pieces)") }, lines.toString())
        val b4 = findings.single { it.rule == "B4-reutilizado" }
        assertEquals("AVISO", b4.severity)
        assertTrue(b4.detail.contains("uno-acc-a, dos-acc-a"), b4.detail)
    }

    @Test
    fun `new script exact reuse fails B3 and similar warns B6`() {
        val (items, _) = builder.build(sampleScripts(), manualText = null)
        val candidate = script(
            slug = "nuevo-acc-a",
            account = "acc-a",
            hook = "hook compartido aqui",
            cta = "guardalo ahora mismo",
        ).script

        val (lines, findings) = builder.checkNew(items, candidate)

        assertTrue(lines.any { it.contains("EXACT") }, lines.toString())
        assertTrue(findings.any { it.rule == "B3-reuso-exacto" && it.severity == "FAIL" }, findings.toString())
        // The CTA "guardalo ahora mismo" is similar (ratio >= 0.8) but not exact.
        assertTrue(findings.any { it.rule == "B6-reuso-similar" }, findings.toString())
    }

    @Test
    fun `new script free pieces report libre`() {
        val (items, _) = builder.build(sampleScripts(), manualText = null)
        val candidate = script(
            slug = "nuevo-acc-a",
            account = "acc-a",
            hook = "un comienzo totalmente nuevo y distinto",
        ).script

        val (lines, findings) = builder.checkNew(items, candidate)
        assertTrue(lines.any { it.contains("-> libre") }, lines.toString())
        assertTrue(findings.isEmpty(), findings.toString())
    }

    @Test
    fun `allowed reuse turns exact matches into similar warnings only`() {
        val manual = """
            - cuenta: acc-a
              tipo: hook
              texto: "hook compartido aqui"
              permitir_reuso: true
        """.trimIndent()
        val (items, _) = builder.build(sampleScripts(), manual)
        val candidate = script(
            slug = "nuevo-acc-a",
            account = "acc-a",
            hook = "hook compartido aqui",
        ).script

        val (_, findings) = builder.checkNew(items, candidate)
        assertTrue(findings.none { it.rule == "B3-reuso-exacto" }, findings.toString())
        assertTrue(findings.any { it.rule == "B6-reuso-similar" }, findings.toString())
    }

    @Test
    fun `claims split sentences and keep only numeric fragments`() {
        val script = script(
            slug = "x-acc-a",
            account = "acc-a",
            hook = "sin numeros aqui",
            extraVoice = "El 50% falla. Esto no tiene numeros. En 3 dias mejora todo? Si, con 7 habitos.",
        ).script

        val claims = builder.claimsOf(script)

        assertEquals(
            listOf("El 50% falla", "En 3 dias mejora todo", "Si, con 7 habitos"),
            claims,
        )
    }
}
