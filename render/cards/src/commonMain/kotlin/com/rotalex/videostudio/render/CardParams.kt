package com.rotalex.videostudio.render

/**
 * Render-local mirror of the domain typed parameter values
 * (`core/domain` `CardParamValue`). Generated chunk sources
 * construct these literals and resolve them from the card sources
 * alone via `--source-root`, so they are real classes here — not
 * typealiases — with the same variant names and fields as the
 * domain hierarchy. A parity test pins the two sides together.
 *
 * Dispatch precedence for migrated cards (§4.3): typed param if
 * present → legacy `|params:` override → legacy `onText`
 * heuristics → hardcoded default.
 */
sealed interface CardParamValue {
    data class Text(
        val value: String,
    ) : CardParamValue

    data class IntValue(
        val value: Int,
    ) : CardParamValue

    data class FloatValue(
        val value: Float,
    ) : CardParamValue

    data class BoolValue(
        val value: Boolean,
    ) : CardParamValue

    data class TextList(
        val value: List<String>,
    ) : CardParamValue

    data class IntList(
        val value: List<Int>,
    ) : CardParamValue

    data class Pairs(
        val value: List<LabelValue>,
    ) : CardParamValue
}

/** One label/value pair (poll options, compare sides). */
data class LabelValue(
    val label: String,
    val value: Int,
)
