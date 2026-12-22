package com.rotalex.videostudio.cli

import com.github.ajalt.clikt.core.CliktCommand
import com.github.ajalt.clikt.core.Context

class VersionCommand : CliktCommand(name = "version") {
    override fun help(context: Context): String = "Print the application version."

    override fun run() {
        echo("video-studio ${AppVersion.VERSION}")
    }
}
