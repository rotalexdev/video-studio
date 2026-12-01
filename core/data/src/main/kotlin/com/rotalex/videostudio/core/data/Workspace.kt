package com.rotalex.videostudio.core.data

import java.nio.file.Files
import java.nio.file.Path

/**
 * The directory that holds accounts, configuration, and generated output.
 *
 * Detection walks up from the current directory until it finds `PLAN.md` or an
 * `accounts/` directory, so the CLI works from the repository root and from
 * nested module directories.
 */
data class Workspace(val root: Path) {
    val accountsDir: Path get() = root.resolve("accounts")
    val configFile: Path get() = root.resolve("video-studio.json")

    companion object {
        fun detect(cwd: Path = Path.of("").toAbsolutePath()): Workspace {
            var current: Path? = cwd.toAbsolutePath().normalize()
            while (current != null) {
                if (Files.isRegularFile(current.resolve("PLAN.md")) ||
                    Files.isDirectory(current.resolve("accounts"))
                ) {
                    return Workspace(current)
                }
                current = current.parent
            }
            return Workspace(cwd.toAbsolutePath().normalize())
        }
    }
}
