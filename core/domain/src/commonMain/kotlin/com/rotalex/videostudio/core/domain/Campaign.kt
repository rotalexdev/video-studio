package com.rotalex.videostudio.core.domain

import kotlinx.serialization.Serializable

/**
 * One weekly-campaign finding.
 *
 * Rule ids (`C1-fecha`, `C2-reanclada`, `C3-calendario`,
 * `C4-cuenta-sin-slots`, `C5-slot-roto`, `C6-campana-corta`) are the
 * legacy machine ids, kept stable for parity tooling. [severity] is
 * the legacy `FAIL` or `AVISO`.
 */
@Serializable
data class CampaignFinding(
    val severity: String,
    val rule: String,
    val detail: String,
)

/**
 * One scheduled episode inside a weekly campaign.
 */
@Serializable
data class CampaignEpisode(
    val date: String,
    val slug: String,
    val topic: String = "",
    val series: String = "",
    val ep: Int? = null,
    val schedules: Map<String, String> = emptyMap(),
)

/**
 * One account's weekly campaign: fixed bio CTA, weekly topic and the
 * episodes planned that week.
 */
@Serializable
data class Campaign(
    val account: String,
    val week: String,
    val fixedCta: String = "",
    val weeklyTopic: String? = null,
    val episodes: List<CampaignEpisode> = emptyList(),
    val slots: Int = 0,
    val note: String? = null,
)

/**
 * The weekly-campaign outcome for one anchored week.
 */
@Serializable
data class CampaignReport(
    val week: String,
    val campaigns: List<Campaign>,
    val findings: List<CampaignFinding>,
)
