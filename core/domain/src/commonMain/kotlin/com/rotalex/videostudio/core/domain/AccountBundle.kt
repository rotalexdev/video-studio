package com.rotalex.videostudio.core.domain

import kotlinx.serialization.Serializable

/**
 * Everything the studio needs to load one account.
 *
 * `theme` and `assets` are optional references to files under the account
 * directory. The manifest is metadata only; it is not required to run a
 * pipeline.
 */
@Serializable
data class AccountBundle(
    val account: Account,
    val bible: StyleBible,
    val series: List<Series> = emptyList(),
    val theme: String? = null,
    val assets: List<String> = emptyList(),
    val manifest: Map<String, String> = emptyMap(),
)
