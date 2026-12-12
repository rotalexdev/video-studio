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
    fun `ratio is symmetric on short pairs without autojunk`() {
        // With autojunk active (200+ char b) CPython itself is asymmetric,
        // because purging depends on the second argument; the forward
        // values above pin that behavior.
        for ((a, b, _) in cases) {
            if (a.length >= 200 || b.length >= 200) continue
            assertEquals(
                DifflibRatio.ratio(a, b),
                DifflibRatio.ratio(b, a),
                0.000001,
                "symmetry($a, $b)",
            )
        }
    }
}
