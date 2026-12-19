package com.rotalex.videostudio.render

/**
 * Render-local mirror of the domain typed parameter values
 * (`core/domain` `CardParamValue`). Generated chunk sources
 * construct these literals and resolve them from the card sources
 * alone via `--source-root`, so this is a real class here — not a
 * typealias.
 *
 * Why a flat string-kind shape instead of a sealed mirror
 * hierarchy (deviation from §4.3, probe-proven): the pinned
 * fast-compose interpreter cannot construct sealed subtypes from
 * source-root files — instances arrive as stand-ins that fail
 * every `is` check (see `docs/fastcompose-api-probe.md` Step 6
 * addendum). Primitive fields and string comparisons do survive,
 * exactly like the `when (cue.onScreen)` dispatch itself. So the
 * mirror carries a [kind] string with the same discriminator
 * values as the domain `@SerialName`s ("text", "int", "float",
 * "bool", "texts", "ints", "pairs") plus one payload field per
 * variant; pairs ride as parallel label/value lists because
 * nested data-class elements lose their fields across the
 * interpreter boundary. A parity test pins kinds to the domain
 * discriminator names.
 *
 * Dispatch precedence for migrated cards (§4.3): typed param if
 * present → legacy `|params:` override → legacy `onText`
 * heuristics → hardcoded default.
 */
data class CardParamValue(
    val kind: String,
    val textValue: String = "",
    val intValue: Int = 0,
    val floatValue: Float = 0f,
    val boolValue: Boolean = false,
    val textList: List<String> = emptyList(),
    val intList: List<Int> = emptyList(),
    val pairLabels: List<String> = emptyList(),
    val pairValues: List<Int> = emptyList(),
)
