package com.rotalex.videostudio.core.domain

/**
 * The outcome of importing a legacy account payload.
 *
 * [accounts] are the bundles that were validated and written. [warnings] carry
 * legacy sections that are recognized but not part of the canonical account
 * yet, so nothing is dropped silently.
 */
data class LegacyImportResult(
    val accounts: List<AccountBundle>,
    val warnings: List<String> = emptyList(),
)
