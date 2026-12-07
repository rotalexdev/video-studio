package com.rotalex.videostudio.core.engine.script

import java.text.Normalizer
import java.util.Locale

/**
 * Legacy text normalization shared by the script linters: lowercase, NFD
 * with combining marks removed, then every run of characters outside
 * `[a-z0-9ñ%]` collapsed to a single space.
 */
internal fun normalizeLegacyText(text: String): String {
    val decomposed = Normalizer.normalize(text.lowercase(Locale.ROOT), Normalizer.Form.NFD)
    val withoutMarks = decomposed.filter { Character.getType(it) != Character.NON_SPACING_MARK.toInt() }
    return withoutMarks
        .replace(NON_WORD, " ")
        .replace(WHITESPACE, " ")
        .trim()
}

private val NON_WORD = Regex("[^a-z0-9ñ%]+")
private val WHITESPACE = Regex("\\s+")
