package com.rotalex.videostudio.core.engine.script

/**
 * The validation-relevant slice of a legacy script style.
 *
 * [minDuration], [maxDuration] and [idealDuration] are seconds. [beatBroll]
 * holds the legacy `broll` flag per beat index, in style order.
 */
data class GuionStyle(
    val id: String,
    val minDuration: Int,
    val maxDuration: Int,
    val idealDuration: Int,
    val ctaRequired: Boolean,
    val beatBroll: List<Boolean>,
)

/**
 * The six legacy styles, ported from the `guionstyles` style catalog.
 */
object GuionStyles {
    val all: List<GuionStyle> = listOf(
        GuionStyle(
            id = "story-turn",
            minDuration = 22,
            maxDuration = 42,
            idealDuration = 30,
            ctaRequired = false,
            beatBroll = listOf(true, false, false, false, false),
        ),
        GuionStyle(
            id = "myth-tear",
            minDuration = 20,
            maxDuration = 34,
            idealDuration = 26,
            ctaRequired = true,
            beatBroll = listOf(true, false, true, false, false),
        ),
        GuionStyle(
            id = "stat-rush",
            minDuration = 20,
            maxDuration = 34,
            idealDuration = 28,
            ctaRequired = true,
            beatBroll = listOf(true, false, false, false, false, false),
        ),
        GuionStyle(
            id = "method-steps",
            minDuration = 26,
            maxDuration = 44,
            idealDuration = 34,
            ctaRequired = true,
            beatBroll = listOf(true, false, false, false, false),
        ),
        GuionStyle(
            id = "objection-chat",
            minDuration = 20,
            maxDuration = 34,
            idealDuration = 28,
            ctaRequired = true,
            beatBroll = listOf(true, false, true, false, false),
        ),
        GuionStyle(
            id = "concept-drop",
            minDuration = 24,
            maxDuration = 40,
            idealDuration = 30,
            ctaRequired = false,
            beatBroll = listOf(true, false, false, false, false),
        ),
    )

    fun find(id: String): GuionStyle? = all.firstOrNull { it.id == id }
}
