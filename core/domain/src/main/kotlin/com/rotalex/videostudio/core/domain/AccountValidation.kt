package com.rotalex.videostudio.core.domain

import kotlinx.serialization.Serializable

@Serializable
data class AccountValidation(
    val valid: Boolean,
    val errors: List<String> = emptyList(),
    val warnings: List<String> = emptyList(),
)
