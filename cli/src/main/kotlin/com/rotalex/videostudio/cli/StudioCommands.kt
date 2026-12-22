package com.rotalex.videostudio.cli

import com.github.ajalt.clikt.core.CliktCommand
import com.github.ajalt.clikt.core.Context

/**
 * `studio` command group (§10.1 `studio serve`). The webApp is
 * delivered from the cache or the matching GitHub Release (see
 * `serve`); there is deliberately no build subcommand.
 */
class StudioCommand : CliktCommand(name = "studio") {
    override fun help(context: Context): String = "Studio server commands (serve)."

    override fun run() = Unit
}
