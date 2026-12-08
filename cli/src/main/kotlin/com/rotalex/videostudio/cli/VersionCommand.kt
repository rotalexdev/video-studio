package com.rotalex.videostudio.cli

import com.github.ajalt.clikt.core.CliktCommand

class VersionCommand : CliktCommand(name = "version") {
    override fun run() {
        echo("video-studio ${AppVersion.VERSION}")
    }
}
