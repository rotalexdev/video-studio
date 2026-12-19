package com.rotalex.videostudio.core.domain

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * One card specification of the render card registry.
 *
 * [textSlots] names the on-screen text slots the card consumes; an
 * empty list means the card renders without text.
 */
@Serializable
data class CardSpec(
    val id: String,
    val category: String,
    val textSlots: List<String> = emptyList(),
    val minDurationS: Double = 0.0,
    val maxDurationS: Double? = null,
    val description: String = "",
    val suggestedDurationS: Double = 0.0,
    val previewText: String = "",
    val previewParams: Map<String, CardParamValue> = emptyMap(),
    val params: List<ParamSpec> = emptyList(),
    val overlaySafe: Boolean = false,
    val enterWindowS: Double = 0.0,
    val exitWindowS: Double = 0.0,
)

/** The type of one typed card parameter (see [ParamSpec]). */
@Serializable
enum class ParamType { TEXT, INT, FLOAT, BOOL, TEXT_LIST, INT_LIST, PAIRS }

/**
 * Schema of one typed card parameter, declared by migrated cards
 * only (schema-less cards keep legacy tolerance). For list types
 * ([ParamType.TEXT_LIST]/[ParamType.INT_LIST]/[ParamType.PAIRS]),
 * [min]/[max] bound the **item count** and [itemMin]/[itemMax]
 * bound each item's numeric value.
 */
@Serializable
data class ParamSpec(
    val name: String,
    val type: ParamType,
    val required: Boolean = false,
    val description: String = "",
    val min: Double? = null,
    val max: Double? = null,
    val allowedValues: List<String> = emptyList(),
    val itemMin: Double? = null,
    val itemMax: Double? = null,
)

/** One label/value pair (poll options, compare sides). */
@Serializable
data class LabelValue(
    val label: String,
    val value: Int,
)

/**
 * One typed card parameter value from a script's `card_params`.
 * The YAML/JSON discriminator is `type` with the
 * [SerialName] values below (e.g. `{type: int, value: 68}`).
 */
@Serializable
sealed interface CardParamValue {
    @Serializable
    @SerialName("text")
    data class Text(
        val value: String,
    ) : CardParamValue

    @Serializable
    @SerialName("int")
    data class IntValue(
        val value: Int,
    ) : CardParamValue

    @Serializable
    @SerialName("float")
    data class FloatValue(
        val value: Float,
    ) : CardParamValue

    @Serializable
    @SerialName("bool")
    data class BoolValue(
        val value: Boolean,
    ) : CardParamValue

    @Serializable
    @SerialName("texts")
    data class TextList(
        val value: List<String>,
    ) : CardParamValue

    @Serializable
    @SerialName("ints")
    data class IntList(
        val value: List<Int>,
    ) : CardParamValue

    @Serializable
    @SerialName("pairs")
    data class Pairs(
        val value: List<LabelValue>,
    ) : CardParamValue
}

/**
 * One scene cue: the card (and stack) shown for a beat's frame range.
 */
@Serializable
data class SceneCue(
    val beatId: String,
    val onScreen: String?,
    val onText: String,
    val stack: List<String> = emptyList(),
    val startFrame: Int,
    val endFrame: Int,
    val cardParams: Map<String, CardParamValue> = emptyMap(),
    val continuityKey: String? = null,
)

/**
 * The embedded render input of one script: identity, account, theme,
 * and cues per beat frame range.
 */
@Serializable
data class Scene(
    val slug: String,
    val account: String,
    val themeAccount: String,
    val cues: List<SceneCue>,
    val themeRoles: Map<String, String> = emptyMap(),
    val fps: Int = 30,
)

/**
 * The pure resolution of one frame against a [Scene]: which beat and
 * card are on screen at that frame, or no beat/card outside every cue.
 */
@Serializable
data class RenderedFrame(
    val frameIndex: Int,
    val beatId: String?,
    val cardId: String?,
    val onText: String,
    val stack: List<String> = emptyList(),
)
