package com.rotalex.videostudio.cli

import com.github.ajalt.clikt.core.CliktCommand

/**
 * `studio` command group (§10.1 `studio serve`). The webApp is
 * delivered from the cache or the matching GitHub Release (see
 * `serve`); there is deliberately no build subcommand.
 */
class StudioCommand : CliktCommand(name = "studio") {
    override fun run() = Unit
}
