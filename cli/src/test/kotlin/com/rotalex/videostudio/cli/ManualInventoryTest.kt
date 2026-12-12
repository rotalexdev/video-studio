package com.rotalex.videostudio.cli

import com.rotalex.videostudio.core.engine.manual.ManualGenerator
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ManualInventoryTest {

    private val inventory = ManualInventory.build(videoStudioRoot())

    @Test
    fun `inventory covers the root command surface`() {
        val names = inventory.map { it.name }.toSet()
        for (expected in listOf(
            "version", "init", "doctor", "board", "status", "pacing", "calendar",
            "retention", "usage", "series", "snapshot", "identity", "playbook",
            "optimize", "manual", "serve", "tui", "account list", "account validate",
            "remote colab run", "job cancel", "format fatigue", "studio serve",
        )) {
            assertTrue(expected in names, "missing from inventory: $expected")
        }
        // The pipeline root is both a runnable command and a group.
        assertTrue("pipeline" in names)
        assertTrue("pipeline daily" in names)
    }

    @Test
    fun `flags come from Clikt registration`() {
        val byName = inventory.associateBy { it.name }
        val board = byName.getValue("board")
        assertTrue("--gate" in board.flags, board.flags.toString())
        assertTrue("--json" in board.flags, board.flags.toString())
        assertTrue(board.hasGate)

        val pacing = byName.getValue("pacing")
        assertTrue("--slug" in pacing.flags, pacing.flags.toString())
        assertTrue("--gate" in pacing.flags, pacing.flags.toString())
        assertEquals("T39", pacing.tid)
        assertEquals("T22", byName.getValue("board").tid)
    }

    @Test
    fun `inventory covers at least 35 tools like the legacy smoke check`() {
        assertTrue(inventory.size >= 35, "inventory has ${inventory.size} tools")
    }

    @Test
    fun `every real tool passes M1 and M2`() {
        val findings = ManualGenerator().evaluate(inventory)
        assertTrue(
            findings.isEmpty(),
            "inventory drift:\n" + findings.joinToString("\n") { "- ${it.rule} ${it.detail}" },
        )
    }
}
