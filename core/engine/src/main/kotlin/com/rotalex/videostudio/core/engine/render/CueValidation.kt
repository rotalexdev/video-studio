package com.rotalex.videostudio.core.engine.render

import com.rotalex.videostudio.core.domain.CardParamValue
import com.rotalex.videostudio.core.domain.CardSpec
import com.rotalex.videostudio.core.domain.ParamSpec
import com.rotalex.videostudio.core.domain.ParamType
import com.rotalex.videostudio.core.domain.Scene
import com.rotalex.videostudio.core.domain.SceneCue

/** Severity of one [ValidationIssue]. */
enum class Severity { ERROR, WARNING }

/**
 * One structured validation finding for a cue. [message] always
 * carries the beat id (`cue <beatId>: ...`) for log readability.
 */
data class ValidationIssue(
    val beatId: String,
    val message: String,
    val severity: Severity,
)

/**
 * Structured production validation (§4.6): every check names its beat.
 */
internal object CueValidator {
    /** Structured validation of a whole scene, with planned cue durations. */
    fun validateSceneStructured(scene: Scene): List<ValidationIssue> =
        scene.cues.flatMap { cue ->
            val fps = if (scene.fps > 0) scene.fps else DEFAULT_FPS
            val durationS = (cue.endFrame - cue.startFrame + 1).toDouble() / fps.toDouble()
            validateCueStructured(cue, durationS)
        }

    /**
     * Structured validation of one cue (§4.6). [durationS] enables
     * duration checks; null (legacy callers) skips them. Every
     * issue message names the beat.
     */
    fun validateCueStructured(
        cue: SceneCue,
        durationS: Double? = null,
    ): List<ValidationIssue> {
        val issues = mutableListOf<ValidationIssue>()
        val onScreen = cue.onScreen
        if (onScreen == null) {
            issues += issue(cue, Severity.ERROR, "no onScreen card")
        } else {
            val spec = CardRegistry.find(onScreen)
            if (spec == null) {
                issues += issue(cue, Severity.ERROR, "unknown card $onScreen")
            } else {
                if (spec.textSlots.isNotEmpty() && cue.onText.isBlank() && cue.cardParams.isEmpty()) {
                    issues += issue(cue, Severity.ERROR, "card $onScreen requires text")
                }
                issues += typedParamIssues(cue, spec)
                issues += legacyParamIssues(cue, spec)
                issues += durationIssues(cue, spec, durationS)
            }
        }
        for (entry in cue.stack) {
            val stackSpec = CardRegistry.find(entry)
            if (stackSpec == null) {
                issues += issue(cue, Severity.ERROR, "unknown stack card $entry")
            } else if (!stackSpec.overlaySafe) {
                issues +=
                    issue(
                        cue,
                        Severity.WARNING,
                        "stack card $entry is not overlay-safe (treated as opaque)",
                    )
            }
        }
        return issues
    }

    private fun typedParamIssues(
        cue: SceneCue,
        spec: CardSpec,
    ): List<ValidationIssue> {
        if (spec.params.isEmpty()) {
            return if (cue.cardParams.isEmpty()) {
                emptyList()
            } else {
                listOf(
                    issue(
                        cue,
                        Severity.WARNING,
                        "typed params ${cue.cardParams.keys} on schema-less card ${spec.id} are ignored by dispatch",
                    ),
                )
            }
        }
        val issues = mutableListOf<ValidationIssue>()
        val declared = spec.params.associateBy { it.name }
        for ((name, value) in cue.cardParams) {
            val paramSpec = declared[name]
            if (paramSpec == null) {
                issues += issue(cue, Severity.ERROR, "unknown typed param '$name' for card ${spec.id}")
            } else {
                issues += typedValueIssues(cue, spec, paramSpec, value)
            }
        }
        if (cue.cardParams.isNotEmpty()) {
            for (paramSpec in spec.params) {
                if (paramSpec.required && paramSpec.name !in cue.cardParams) {
                    issues +=
                        issue(
                            cue,
                            Severity.ERROR,
                            "missing required typed param '${paramSpec.name}' for card ${spec.id}",
                        )
                }
            }
        }
        return issues
    }

    private fun textValueIssues(
        cue: SceneCue,
        spec: CardSpec,
        paramSpec: ParamSpec,
        text: String,
    ): List<ValidationIssue> =
        when {
            paramSpec.required && text.isBlank() -> {
                listOf(
                    issue(
                        cue,
                        Severity.ERROR,
                        "param '${paramSpec.name}' for card ${spec.id} is empty (required)",
                    ),
                )
            }

            paramSpec.allowedValues.isNotEmpty() && text !in paramSpec.allowedValues -> {
                listOf(
                    issue(
                        cue,
                        Severity.ERROR,
                        "param '${paramSpec.name}' for card ${spec.id} is '$text', " +
                            "not in ${paramSpec.allowedValues}",
                    ),
                )
            }

            else -> emptyList()
        }

    private fun typedValueIssues(
        cue: SceneCue,
        spec: CardSpec,
        paramSpec: ParamSpec,
        value: CardParamValue,
    ): List<ValidationIssue> {
        val actualType = paramTypeOf(value)
        if (actualType != paramSpec.type) {
            return listOf(
                issue(
                    cue,
                    Severity.ERROR,
                    "param '${paramSpec.name}' for card ${spec.id} has type $actualType, expected ${paramSpec.type}",
                ),
            )
        }
        val where = "'${paramSpec.name}' for card ${spec.id}"
        return when (value) {
            is CardParamValue.Text -> textValueIssues(cue, spec, paramSpec, value.value)
            is CardParamValue.IntValue ->
                listOfNotNull(
                    boundIssue(
                        cue,
                        where,
                        value.value.toDouble(),
                        (paramSpec.min to paramSpec.max),
                        "is ${value.value}",
                    ),
                )
            is CardParamValue.FloatValue ->
                listOfNotNull(
                    boundIssue(
                        cue,
                        where,
                        value.value.toDouble(),
                        (paramSpec.min to paramSpec.max),
                        "is ${value.value}",
                    ),
                )
            is CardParamValue.BoolValue -> emptyList()
            is CardParamValue.TextList ->
                listOfNotNull(countIssue(cue, where, paramSpec, value.value.size))
            is CardParamValue.IntList -> intListIssues(cue, where, paramSpec, value.value)
            is CardParamValue.Pairs ->
                listOfNotNull(countIssue(cue, where, paramSpec, value.value.size)) +
                    value.value.mapNotNull { pair ->
                        boundIssue(
                            cue,
                            where,
                            pair.value.toDouble(),
                            (paramSpec.itemMin to paramSpec.itemMax),
                            "has pair '${pair.label}' = ${pair.value}",
                        )
                    }
        }
    }

    private fun boundIssue(
        cue: SceneCue,
        where: String,
        value: Double,
        bounds: Pair<Double?, Double?>,
        subject: String,
    ): ValidationIssue? {
        val minBound = bounds.first
        val maxBound = bounds.second
        val belowMin = minBound != null && value < minBound
        val aboveMax = maxBound != null && value > maxBound
        return if (belowMin || aboveMax) {
            issue(
                cue,
                Severity.ERROR,
                "param $where $subject, " +
                    "outside [$minBound, $maxBound]",
            )
        } else {
            null
        }
    }

    private fun intListIssues(
        cue: SceneCue,
        where: String,
        paramSpec: ParamSpec,
        values: List<Int>,
    ): List<ValidationIssue> =
        listOfNotNull(countIssue(cue, where, paramSpec, values.size)) +
            values.mapNotNull { item ->
                boundIssue(
                    cue,
                    where,
                    item.toDouble(),
                    (paramSpec.itemMin to paramSpec.itemMax),
                    "has item $item",
                )
            }

    private fun countIssue(
        cue: SceneCue,
        where: String,
        paramSpec: ParamSpec,
        count: Int,
    ): ValidationIssue? =
        boundIssue(
            cue,
            where,
            count.toDouble(),
            (paramSpec.min to paramSpec.max),
            "has $count items",
        )

    /**
     * Unknown legacy `|params:` keys are warnings, never errors
     * (§4.6): known keys are every key dispatch reads today
     * ([LEGACY_PARAM_KEYS]) plus declared schema names.
     */
    private fun legacyParamIssues(
        cue: SceneCue,
        spec: CardSpec,
    ): List<ValidationIssue> {
        val declared = spec.params.map { it.name }.toSet()
        val markerIndex = cue.onText.lastIndexOf("|params:")
        if (markerIndex < 0) {
            return emptyList()
        }
        val tail = cue.onText.substring(markerIndex + "|params:".length)
        val keys =
            tail.split(';').mapNotNull { part ->
                val equals = part.indexOf('=')
                if (equals <= 0) null else part.substring(0, equals).trim().ifEmpty { null }
            }
        return keys
            .filter { it !in LEGACY_PARAM_KEYS && it !in declared }
            .map { key ->
                issue(cue, Severity.WARNING, "unknown legacy param '$key' for card ${spec.id} (tolerated)")
            }
    }

    private fun durationIssues(
        cue: SceneCue,
        spec: CardSpec,
        durationS: Double?,
    ): List<ValidationIssue> {
        if (durationS == null) {
            return emptyList()
        }
        val issues = mutableListOf<ValidationIssue>()
        if (spec.minDurationS > 0.0 && durationS < spec.minDurationS) {
            issues +=
                issue(
                    cue,
                    Severity.ERROR,
                    "card ${spec.id} duration ${durationS}s below minimum ${spec.minDurationS}s",
                )
        }
        val maxDuration = spec.maxDurationS
        if (maxDuration != null && durationS > maxDuration) {
            issues +=
                issue(
                    cue,
                    Severity.ERROR,
                    "card ${spec.id} duration ${durationS}s above maximum ${spec.maxDurationS}s",
                )
        }
        if (spec.suggestedDurationS > 0.0) {
            val low = spec.suggestedDurationS * SUGGESTED_LOW_FACTOR
            val high = spec.suggestedDurationS * SUGGESTED_HIGH_FACTOR
            if (durationS < low || durationS > high) {
                issues +=
                    issue(
                        cue,
                        Severity.WARNING,
                        "card ${spec.id} duration ${durationS}s far from suggested ${spec.suggestedDurationS}s",
                    )
            }
        }
        return issues
    }

    private const val DEFAULT_FPS: Int = 30
    private const val SUGGESTED_LOW_FACTOR: Double = 0.5
    private const val SUGGESTED_HIGH_FACTOR: Double = 2.0

    /** Every legacy `|params:` key the render dispatch reads today. */
    private val LEGACY_PARAM_KEYS: Set<String> =
        setOf(
            "a",
            "aLabel",
            "after",
            "author",
            "b",
            "bLabel",
            "before",
            "body",
            "button",
            "content",
            "correct",
            "current",
            "date",
            "definition",
            "delta",
            "filled",
            "footer",
            "front",
            "initials",
            "items",
            "label",
            "labels",
            "leftTitle",
            "leftValue",
            "lines",
            "name",
            "new",
            "options",
            "percent",
            "points",
            "reply",
            "rightTitle",
            "rightValue",
            "role",
            "seed",
            "sublabel",
            "term",
            "tip",
            "title",
            "total",
            "truth",
            "value",
            "values",
            "word",
            "words",
        )
}

private fun paramTypeOf(value: CardParamValue): ParamType =
    when (value) {
        is CardParamValue.Text -> ParamType.TEXT
        is CardParamValue.IntValue -> ParamType.INT
        is CardParamValue.FloatValue -> ParamType.FLOAT
        is CardParamValue.BoolValue -> ParamType.BOOL
        is CardParamValue.TextList -> ParamType.TEXT_LIST
        is CardParamValue.IntList -> ParamType.INT_LIST
        is CardParamValue.Pairs -> ParamType.PAIRS
    }

private fun issue(
    cue: SceneCue,
    severity: Severity,
    detail: String,
): ValidationIssue = ValidationIssue(cue.beatId, "cue ${cue.beatId}: $detail", severity)
