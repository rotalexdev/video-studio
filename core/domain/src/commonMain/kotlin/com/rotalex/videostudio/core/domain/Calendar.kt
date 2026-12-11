package com.rotalex.videostudio.core.domain

import kotlinx.serialization.Serializable

/**
 * One calendar finding.
 *
 * Rule ids (`C1-horario`, `C3-dia-cuenta`, `C4-cuenta-registrada`) are
 * the legacy machine ids, kept stable for parity tooling. [severity] is
 * the legacy `FAIL` or `AVISO`.
 */
@Serializable
data class CalendarFinding(
    val severity: String,
    val rule: String,
    val detail: String,
)

/**
 * One scheduled publication entry: a ready script placed on a date with
 * its per-platform times (tiktok, reels +30 min, shorts +60 min).
 */
@Serializable
data class CalendarEntry(
    val date: String,
    val account: String,
    val slug: String,
    val topic: String = "",
    val durationS: Double? = null,
    val series: String? = null,
    val schedules: Map<String, String> = emptyMap(),
    val folder: String = "",
    val kitReady: Boolean = false,
)

/**
 * The publication calendar outcome from a given start date.
 */
@Serializable
data class CalendarReport(
    val from: String,
    val entries: List<CalendarEntry>,
    val findings: List<CalendarFinding>,
)

/**
 * One account as the calendar consumes it: id plus the base
 * publication time (`HH:mm`). An empty schedule means the account has
 * no base time configured (legacy rule C1).
 */
@Serializable
data class CalendarAccountInput(
    val account: String,
    val schedule: String = "",
)
