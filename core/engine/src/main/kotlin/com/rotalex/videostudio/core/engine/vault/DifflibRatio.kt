package com.rotalex.videostudio.core.engine.vault

/**
 * Faithful port of CPython `difflib.SequenceMatcher.ratio()` with
 * autojunk enabled (the default): gestalt pattern matching —
 * recursively find the longest contiguous matching block, sum the
 * block sizes `M`, and return `2*M / (len(a) + len(b))` (1.0 when
 * both strings are empty). Popular characters (those occurring in
 * more than 1% of a 200+ character `b`) are purged from the index,
 * exactly like CPython.
 */
object DifflibRatio {

    fun ratio(first: String, second: String): Double {
        val matches = matchingBlocks(first, second).sumOf { it.size }
        val total = first.length + second.length
        return if (total == 0) 1.0 else 2.0 * matches / total
    }

    private data class Block(val i: Int, val j: Int, val size: Int)

    private fun matchingBlocks(a: String, b: String): List<Block> {
        val b2j = HashMap<Char, MutableList<Int>>()
        for ((index, ch) in b.withIndex()) {
            b2j.getOrPut(ch) { mutableListOf() } += index
        }
        // Autojunk: purge popular elements when b is long.
        if (b.length >= 200) {
            val test = b.length / 100 + 1
            val popular = b2j.filterValues { it.size > test }.keys
            for (ch in popular) b2j.remove(ch)
        }

        val blocks = mutableListOf<Block>()
        val ranges = ArrayDeque<IntArray>()
        ranges.addLast(intArrayOf(0, a.length, 0, b.length))
        while (ranges.isNotEmpty()) {
            val (alo, ahi, blo, bhi) = ranges.removeFirst()
            val block = longestMatch(a, b, b2j, alo, ahi, blo, bhi)
            if (block.size > 0) {
                blocks += block
                if (alo < block.i && blo < block.j) {
                    ranges.addLast(intArrayOf(alo, block.i, blo, block.j))
                }
                if (block.i + block.size < ahi && block.j + block.size < bhi) {
                    ranges.addLast(
                        intArrayOf(
                            block.i + block.size, ahi,
                            block.j + block.size, bhi,
                        ),
                    )
                }
            }
        }
        return blocks
    }

    private fun longestMatch(
        a: String,
        b: String,
        b2j: Map<Char, List<Int>>,
        alo: Int,
        ahi: Int,
        blo: Int,
        bhi: Int,
    ): Block {
        var bestI = alo
        var bestJ = blo
        var bestSize = 0
        var j2len = HashMap<Int, Int>()
        for (i in alo until ahi) {
            val indices = b2j[a[i]] ?: continue
            val newj2len = HashMap<Int, Int>()
            for (j in indices) {
                if (j < blo) continue
                if (j >= bhi) break
                val size = (j2len[j - 1] ?: 0) + 1
                newj2len[j] = size
                if (size > bestSize) {
                    bestI = i - size + 1
                    bestJ = j - size + 1
                    bestSize = size
                }
            }
            j2len = newj2len
        }
        return Block(bestI, bestJ, bestSize)
    }
}
