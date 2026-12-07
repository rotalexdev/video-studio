package com.rotalex.videostudio.core.engine.audio

import com.rotalex.videostudio.core.domain.DevicePlan
import com.rotalex.videostudio.core.domain.HardwareProfile
import com.rotalex.videostudio.core.domain.ModelSpec

/**
 * Chooses the execution backend/device for a [ModelSpec] on a probed
 * [HardwareProfile], deterministically and with the reason recorded.
 *
 * Insufficient RAM always falls back to `cpu`. Otherwise the first GPU
 * backend in the spec (expanding `best` to cuda → vulkan → metal → cpu)
 * wins when a GPU device is present; without one, `cpu` is used.
 */
class DevicePlanner {
    fun plan(profile: HardwareProfile, spec: ModelSpec): DevicePlan {
        val threads = maxOf(profile.cpuCores, 1)
        val minRam = spec.minRamGb ?: 0.0
        if (profile.ramGb < minRam) {
            return DevicePlan(
                backend = "cpu",
                device = null,
                threads = threads,
                reason = "insufficient RAM: ${profile.ramGb} GB available, $minRam GB required; " +
                    "falling back to cpu",
            )
        }

        val candidates = expandBest(spec.backends.ifEmpty { listOf("cpu") })
        val gpuDevice = profile.devices.firstOrNull { it.kind.equals("gpu", ignoreCase = true) }
        if (gpuDevice != null) {
            val gpuBackend = candidates.firstOrNull { it in GPU_BACKENDS }
            if (gpuBackend != null) {
                return DevicePlan(
                    backend = gpuBackend,
                    device = gpuDevice.name,
                    threads = threads,
                    reason = "gpu device '${gpuDevice.name}' available and RAM sufficient",
                )
            }
        }

        val chosen = if ("cpu" in candidates) "cpu" else candidates.first()
        val reason = if (gpuDevice == null && candidates.any { it in GPU_BACKENDS }) {
            "no GPU device detected; using cpu"
        } else {
            "using $chosen backend"
        }
        return DevicePlan(
            backend = chosen,
            device = null,
            threads = threads,
            reason = reason,
        )
    }

    private fun expandBest(backends: List<String>): List<String> {
        val expanded = mutableListOf<String>()
        for (backend in backends) {
            if (backend == "best") {
                for (candidate in listOf("cuda", "vulkan", "metal", "cpu")) {
                    if (candidate !in expanded) expanded += candidate
                }
            } else if (backend !in expanded) {
                expanded += backend
            }
        }
        return expanded
    }

    private companion object {
        val GPU_BACKENDS = setOf("cuda", "vulkan", "metal")
    }
}
