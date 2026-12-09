package com.rotalex.videostudio.core.domain

import kotlinx.serialization.Serializable

/**
 * One detected hardware device.
 */
@Serializable
data class HardwareDevice(
    val name: String,
    val kind: String,
)

/**
 * The probed machine profile used for device planning.
 */
@Serializable
data class HardwareProfile(
    val os: String,
    val arch: String,
    val cpuCores: Int,
    val ramGb: Double,
    val devices: List<HardwareDevice> = emptyList(),
)

/**
 * The chosen execution device for a model, with the reason recorded.
 */
@Serializable
data class DevicePlan(
    val backend: String,
    val device: String? = null,
    val threads: Int,
    val reason: String,
)
