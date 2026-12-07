package com.rotalex.videostudio.cli

import com.github.ajalt.clikt.core.CliktCommand
import com.github.ajalt.clikt.core.ProgramResult
import com.github.ajalt.clikt.parameters.arguments.argument
import com.github.ajalt.clikt.parameters.options.flag
import com.github.ajalt.clikt.parameters.options.option
import com.github.ajalt.clikt.parameters.options.required
import com.github.ajalt.clikt.parameters.types.int
import com.github.ajalt.clikt.parameters.types.path
import com.rotalex.videostudio.core.domain.FrameChunk
import com.rotalex.videostudio.core.domain.FramePlan
import com.rotalex.videostudio.core.engine.render.CaptionsBuilder
import com.rotalex.videostudio.core.engine.render.ChunkPlanner
import com.rotalex.videostudio.core.engine.render.FramePlanner
import com.rotalex.videostudio.core.engine.script.LegacyScriptReader
import java.nio.file.Files
import java.util.Locale
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

class RenderCommand : CliktCommand(name = "render") {
    override fun run() = Unit
}

@Serializable
private data class RenderPlanOutput(
    val plan: FramePlan,
    val chunks: List<FrameChunk>,
)

class RenderPlanCommand : CliktCommand(name = "plan") {
    private val script by argument("script").path()
    private val slug by option("--slug").required()
    private val chunkSize by option("--chunk-size").int()
    private val json by option("--json").flag()

    override fun run() {
        val parsed = try {
            LegacyScriptReader().read(script)
        } catch (error: IllegalArgumentException) {
            echo(error.message)
            throw ProgramResult(5)
        }
        val plan = FramePlanner().plan(parsed, slug = slug)
        val chunks = try {
            ChunkPlanner().plan(plan.totalFrames, chunkSize = chunkSize ?: ChunkPlanner.DEFAULT_CHUNK_SIZE)
        } catch (error: IllegalArgumentException) {
            echo(error.message)
            throw ProgramResult(5)
        }

        if (json) {
            echo(
                Json { prettyPrint = true; encodeDefaults = true }
                    .encodeToString(RenderPlanOutput(plan, chunks)),
            )
            return
        }

        echo("plan: ${plan.slug} (${plan.totalFrames} frames · ${plan.durationS}s · hook ${plan.hookFrames} frames)")
        for ((beatId, count) in plan.frames.groupBy { it.beatId }) {
            echo("- $beatId: $count frames")
        }
        for (chunk in chunks) {
            val name = String.format(Locale.ROOT, "chunk-%03d", chunk.index)
            echo("- $name: frames ${chunk.startFrame}-${chunk.startFrame + chunk.frameCount - 1} (${chunk.frameCount})")
        }
    }
}

class CaptionsCommand : CliktCommand(name = "captions") {
    override fun run() = Unit
}

class CaptionsBuildCommand : CliktCommand(name = "build") {
    private val script by argument("script").path()
    private val outDir by option("--out-dir").path().required()

    override fun run() {
        val parsed = try {
            LegacyScriptReader().read(script)
        } catch (error: IllegalArgumentException) {
            echo(error.message)
            throw ProgramResult(5)
        }
        val builder = CaptionsBuilder()
        val beatCues = builder.beatCues(parsed)
        val wordCues = builder.wordCues(parsed)
        val files = mapOf(
            "captions.srt" to builder.formatSrt(wordCues),
            "captions.ass" to builder.formatAss(wordCues),
            "subs-beats.srt" to builder.formatSrt(beatCues),
            "subs-beats.vtt" to builder.formatVtt(beatCues),
        )
        Files.createDirectories(outDir)
        for ((name, content) in files) {
            Files.writeString(outDir.resolve(name), content)
        }
        echo("captions: ${wordCues.size} word cues · ${beatCues.size} beat cues -> $outDir")
    }
}
