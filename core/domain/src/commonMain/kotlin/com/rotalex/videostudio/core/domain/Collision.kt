package com.rotalex.videostudio.core.domain

import kotlinx.serialization.Serializable

/**
 * One script-pair similarity of the collision check: the maximum of
 * the four legacy metrics (`redaccion`, `vocabulario`, `hook`,
 * `tema`) and which metric produced it.
 */
@Serializable
data class CollisionPair(
    val a: String,
    val b: String,
    val accountA: String = "",
    val accountB: String = "",
    val sim: Double,
    val via: String,
)

/**
 * The collision outcome over a corpus: all pairs sorted by
 * descending similarity, plus the clash/warning subsets.
 */
@Serializable
data class CollisionReport(
    val pairs: List<CollisionPair> = emptyList(),
    val clashes: List<CollisionPair> = emptyList(),
    val warnings: List<CollisionPair> = emptyList(),
    val warningThreshold: Double = 0.42,
    val clashThreshold: Double = 0.55,
)
