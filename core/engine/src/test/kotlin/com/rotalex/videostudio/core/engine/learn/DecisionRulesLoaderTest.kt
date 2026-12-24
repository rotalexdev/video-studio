package com.rotalex.videostudio.core.engine.learn

import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class DecisionRulesLoaderTest {
    @TempDir
    lateinit var temp: Path

    private fun writeRules(body: String) {
        val fabrica = temp.resolve("fabrica-guiones")
        Files.createDirectories(fabrica)
        Files.writeString(fabrica.resolve("reglas-decision.json"), body)
    }

    @Test
    fun `missing rules file means the documented defaults`() {
        assertEquals(DecisionRules.DEFAULT, DecisionRulesLoader.load(temp))
    }

    @Test
    fun `present file overrides the default field by field`() {
        writeRules("""{"minViews": 250.0, "schemaVersion": 1}""")

        val rules = DecisionRulesLoader.load(temp)

        assertEquals(250.0, rules.minViews)
        assertEquals(DecisionRules.DEFAULT.minSamples, rules.minSamples)
        assertEquals(DecisionRules.DEFAULT.retentionPromote, rules.retentionPromote)
    }

    @Test
    fun `malformed rules fail naming the field and never fall back silently`() {
        writeRules("""{"sendsKill": 9.0, "sendsPromote": 5.0}""")
        val ordering =
            assertFailsWith<LearnRulesException> { DecisionRulesLoader.load(temp) }
        assertTrue(ordering.message.orEmpty().contains("sendsKill"), ordering.message)

        writeRules("""{"schemaVersion": 2}""")
        val version =
            assertFailsWith<LearnRulesException> { DecisionRulesLoader.load(temp) }
        assertTrue(version.message.orEmpty().contains("schemaVersion"), version.message)

        writeRules("""{"minSamples": 0}""")
        val samples =
            assertFailsWith<LearnRulesException> { DecisionRulesLoader.load(temp) }
        assertTrue(samples.message.orEmpty().contains("minSamples"), samples.message)

        writeRules("""{"unknownField": true}""")
        val unknown =
            assertFailsWith<LearnRulesException> { DecisionRulesLoader.load(temp) }
        assertTrue(unknown.message.orEmpty().contains("unknownField"), unknown.message)

        writeRules("not json")
        assertFailsWith<LearnRulesException> { DecisionRulesLoader.load(temp) }
    }
}
