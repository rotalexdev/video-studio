package com.rotalex.videostudio.core.engine.vault

import kotlin.test.Test
import kotlin.test.assertEquals

class DifflibRatioTest {

    // Expected values computed with CPython difflib.SequenceMatcher(None, a, b).ratio()
    // (autojunk on), the exact algorithm this port reproduces.
    private val cases = listOf(
        Triple("abcd", "abce", 0.75),
        Triple("kitten", "sitting", 0.615385),
        Triple("hola mundo cruel", "hola mundo", 0.769231),
        Triple("aaaaab", "baaaaa", 0.833333),
        Triple("", "", 1.0),
        Triple("abc", "", 0.0),
        Triple("flour", "flourish", 0.769231),
        Triple("gumbo", "gambol", 0.727273),
        Triple(
            "una frase de prueba larga para autojunk check una frase de prueba larga para autojunk check",
            "una frase de prueba larga para autojunk check distinta",
            0.662069,
        ),
    )

    @Test
    fun `ratio matches CPython difflib on reference pairs`() {
        for ((a, b, expected) in cases) {
            val actual = DifflibRatio.ratio(a, b)
            assertEquals(expected, actual, 0.000001, "ratio($a, $b)")
        }
    }

    @Test
    fun `ratio is symmetric on the short reference pairs`() {
        // CPython verified symmetric on these; the long autojunk pair is
        // asymmetric in CPython itself (gestalt matching is order
        // dependent), pinned separately below.
        for ((a, b, _) in cases.dropLast(1)) {
            assertEquals(
                DifflibRatio.ratio(a, b),
                DifflibRatio.ratio(b, a),
                0.000001,
                "symmetry($a, $b)",
            )
        }
    }

    @Test
    fun `long pair matches CPython in both directions`() {
        val (_, b, _) = cases.last()
        val a = cases.last().first
        assertEquals(0.675862, DifflibRatio.ratio(b, a), 0.000001)
        assertEquals(0.662069, DifflibRatio.ratio(a, b), 0.000001)
    }
}
