package com.rotalex.videostudio.core.engine.audio

import com.rotalex.videostudio.core.domain.ModelInstallOutcome
import com.rotalex.videostudio.core.domain.ModelInstallSpec
import java.nio.file.Files
import java.nio.file.Path

/**
 * Installs audio.cpp model packages through `audiocpp_model_manager`.
 *
 * Runs `install <package-id> --models-root <dir>` (long timeout by
 * default, since installs download), then verifies every file in the
 * optional spec by SHA-256. Without a spec it only discovers what
 * landed under the root and claims no integrity.
 */
class ModelInstaller(
    binary: Path? = locateDefaultBinary(),
    runner: CommandRunner? = null,
    timeoutSeconds: Long = 1800,
) {
    private val resolvedBinary: Path? = binary
    private val commandRunner: CommandRunner = runner ?: ProcessCommandRunner(timeoutSeconds)

    fun install(
        packageId: String,
        modelsRoot: Path,
        spec: ModelInstallSpec? = null,
    ): ModelInstallOutcome {
        val bin = resolvedBinary
            ?: throw IllegalStateException(
                "audiocpp_model_manager binary not found on PATH or AUDIOCPP_MODEL_MANAGER",
            )
        Files.createDirectories(modelsRoot)
        val outcome = commandRunner.run(
            listOf(bin.toString(), "install", packageId, "--models-root", modelsRoot.toString()),
        )
        if (outcome.exitCode != 0) {
            val detail = outcome.stderr.ifBlank { outcome.stdout }.trim()
            throw IllegalStateException(
                "audiocpp_model_manager install failed (exit ${outcome.exitCode}): ${detail.take(200)}",
            )
        }

        if (spec != null) {
            for (file in spec.files) {
                val target = modelsRoot.resolve(file.path)
                if (!Files.isRegularFile(target)) {
                    throw IllegalStateException("installed file missing: ${file.path}")
                }
                val actual = sha256Hex(Files.readAllBytes(target))
                if (actual != file.sha256.lowercase()) {
                    throw IllegalStateException(
                        "installed file sha256 mismatch: ${file.path} " +
                            "(expected ${file.sha256}, got $actual)",
                    )
                }
            }
            return ModelInstallOutcome(
                packageId = packageId,
                modelsRoot = modelsRoot.toString(),
                verifiedFiles = spec.files.size,
                files = spec.files.map { it.path },
            )
        }

        val discovered = Files.walk(modelsRoot).use { stream ->
            stream
                .filter { Files.isRegularFile(it) }
                .map { modelsRoot.relativize(it).toString().replace('\\', '/') }
                .sorted()
                .toList()
        }
        return ModelInstallOutcome(
            packageId = packageId,
            modelsRoot = modelsRoot.toString(),
            verifiedFiles = 0,
            files = discovered,
        )
    }

    private companion object {
        fun locateDefaultBinary(): Path? = BinaryLocator.locate(
            "audiocpp_model_manager",
            configuredPath = System.getenv("AUDIOCPP_MODEL_MANAGER")
                ?.takeIf { it.isNotBlank() }
                ?.let { Path.of(it) },
        )
    }
}
