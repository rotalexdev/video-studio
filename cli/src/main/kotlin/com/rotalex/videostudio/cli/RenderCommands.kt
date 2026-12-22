package com.rotalex.videostudio.cli

import com.github.ajalt.clikt.core.CliktCommand
import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.core.ProgramResult
import com.github.ajalt.clikt.parameters.arguments.argument
import com.github.ajalt.clikt.parameters.options.flag
import com.github.ajalt.clikt.parameters.options.help
import com.github.ajalt.clikt.parameters.options.option
import com.github.ajalt.clikt.parameters.options.required
import com.github.ajalt.clikt.parameters.types.int
import com.github.ajalt.clikt.parameters.types.path
import com.rotalex.videostudio.core.domain.FrameChunk
import com.rotalex.videostudio.core.domain.FramePlan
import com.rotalex.videostudio.core.accounts.FileAccountStore
import com.rotalex.videostudio.core.data.Workspace
import com.rotalex.videostudio.core.engine.render.CaptionsBuilder
import com.rotalex.videostudio.core.engine.render.ChunkPlanner
import com.rotalex.videostudio.core.engine.render.FramePlanner
import com.rotalex.videostudio.core.engine.render.FramesGenerator
import com.rotalex.videostudio.core.domain.ThemeTokens
import com.rotalex.videostudio.core.engine.render.PublishKitBuilder
import com.rotalex.videostudio.core.engine.render.RenderGestorChecker
import com.rotalex.videostudio.core.engine.render.RenderStatusService
import com.rotalex.videostudio.core.engine.render.RenderVideoRequest
import com.rotalex.videostudio.core.engine.render.RenderVideoService
import com.rotalex.videostudio.core.engine.render.ThemeTokensLoader
import com.rotalex.videostudio.core.engine.script.BibleLintService
import com.rotalex.videostudio.core.engine.script.LegacyScriptReader
import java.nio.file.Files
import java.security.MessageDigest
import java.util.Locale
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

class RenderCommand : CliktCommand(name = "render") {
    override fun help(context: Context): String = "Plan and run renders: plan, theme, frames, video, status and gestor."

    override fun run() = Unit
}

@Serializable
private data class RenderPlanOutput(
    val plan: FramePlan,
    val chunks: List<FrameChunk>,
)

class RenderPlanCommand : CliktCommand(name = "plan") {
    override fun help(context: Context): String = "Plan render chunks for a script."

    private val script by argument("script").path()
    private val slug by option("--slug").required()
    private val chunkSize by option("--chunk-size").int().help("Render chunk size.")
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
    override fun help(context: Context): String = "Build captions (captions build)."

    override fun run() = Unit
}

class CaptionsBuildCommand : CliktCommand(name = "build") {
    override fun help(context: Context): String = "Build per-beat captions (ASS/SRT/VTT) (T30)."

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

class PublishCommand : CliktCommand(name = "publish") {
    override fun help(context: Context): String = "Build publishing kits (publish kit)."

    override fun run() = Unit
}

class PublishKitCommand : CliktCommand(name = "kit") {
    override fun help(context: Context): String = "Deterministic publishing kit zip (T8)."

    private val script by argument("script").path()
    private val salidas by option("--salidas").path().required().help("Directory with the rendered output packages.")
    private val outDir by option("--out-dir").path()
    private val json by option("--json").flag()

    override fun run() {
        val parsed = try {
            LegacyScriptReader().read(script)
        } catch (error: IllegalArgumentException) {
            echo(error.message)
            throw ProgramResult(5)
        }
        val scriptSha = sha256HexOf(script)
        val packageDir = PublishKitBuilder.findPackageBySha(salidas, scriptSha) ?: run {
            echo("No package found for script sha $scriptSha in $salidas")
            throw ProgramResult(1)
        }
        val durationS = try {
            val manifest = Json.parseToJsonElement(
                Files.readString(packageDir.resolve("manifest.json")),
            ) as? JsonObject
            ((manifest?.get("timeline") as? JsonObject)?.get("duracion_s") as? JsonPrimitive)
                ?.doubleOrNull
        } catch (error: Exception) {
            echo("Unreadable manifest in $packageDir: ${error.message}")
            throw ProgramResult(1)
        } ?: run {
            echo("Manifest has no timeline.duracion_s: $packageDir")
            throw ProgramResult(1)
        }

        val publication = FileAccountStore(Workspace.detect().root)
            .get(parsed.account)?.account?.publication
        val slug = BibleLintService.slugOf(script.fileName.toString())
        val result = try {
            PublishKitBuilder().build(
                script = parsed,
                slug = slug,
                scriptSha256 = scriptSha,
                packageDir = packageDir,
                durationS = durationS,
                publication = publication,
            )
        } catch (error: IllegalArgumentException) {
            echo(error.message)
            throw ProgramResult(1)
        }

        val targetDir = outDir ?: packageDir.resolve("publish")
        Files.createDirectories(targetDir)
        Files.writeString(targetDir.resolve("caption-tiktok.txt"), result.tiktok + "\n")
        Files.writeString(targetDir.resolve("caption-reels.txt"), result.reels + "\n")
        Files.writeString(
            targetDir.resolve("caption-shorts.txt"),
            "${result.shortsTitle}\n\n${result.shortsDescription}\n",
        )
        val kitJson = Json { prettyPrint = true; encodeDefaults = true }
            .encodeToString(result.kit)
        Files.writeString(targetDir.resolve("publish-kit.json"), kitJson + "\n")

        if (json) {
            echo(kitJson)
        } else {
            echo("publish kit: ${result.kit.slug} -> $targetDir (3 captions + kit)")
        }
    }
}

private fun sha256HexOf(path: java.nio.file.Path): String {
    val digest = MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(path))
    return digest.joinToString("") { "%02x".format(it) }
}

class RenderThemeCommand : CliktCommand(name = "theme") {
    override fun help(context: Context): String = "Resolve theme tokens for a script/account."

    private val account by argument("account")
    private val dark by option("--dark").flag()
    private val json by option("--json").flag()

    override fun run() {
        val tokens = try {
            ThemeTokensLoader().loadBundled(account)
        } catch (error: IllegalArgumentException) {
            echo(error.message)
            throw ProgramResult(5)
        }

        if (json) {
            echo(Json { prettyPrint = true; encodeDefaults = true }.encodeToString(tokens))
            return
        }

        val schemeName = if (dark) "dark" else "light"
        echo("theme: ${tokens.meta.account} ($schemeName · seed ${tokens.meta.seed} · ${tokens.meta.variant})")
        for (role in ThemeTokens.SCHEME_ROLES) {
            echo("- $role: ${tokens.color(role, dark) ?: "(missing)"}")
        }
        val missing = tokens.missingRoles(dark)
        if (missing.isEmpty()) {
            echo("roles: ${ThemeTokens.SCHEME_ROLES.size}/${ThemeTokens.SCHEME_ROLES.size} present")
        } else {
            echo("missing roles: ${missing.joinToString(", ")}")
        }
    }
}

class RenderFramesCommand : CliktCommand(name = "frames") {
    override fun help(context: Context): String = "Render still frames through fast-compose."

    private val script by argument("script").path()
    private val slug by option("--slug").required()
    private val outDir by option("--out-dir").path().required()
    private val chunkSize by option("--chunk-size").int().help("Render chunk size.")
    private val themeAccount by option("--theme-account").help("Bundled theme account id.")

    override fun run() {
        val parsed = try {
            LegacyScriptReader().read(script)
        } catch (error: IllegalArgumentException) {
            echo(error.message)
            throw ProgramResult(5)
        }
        val resolvedTheme = themeAccount ?: parsed.account
        val themeRoles = try {
            ThemeTokensLoader.paletteRoles(ThemeTokensLoader().loadBundled(resolvedTheme))
        } catch (error: IllegalArgumentException) {
            echo(error.message)
            throw ProgramResult(5)
        }
        val plan = FramePlanner().plan(parsed, slug = slug)
        val chunks = try {
            ChunkPlanner().plan(
                plan.totalFrames,
                chunkSize = chunkSize ?: ChunkPlanner.DEFAULT_CHUNK_SIZE,
            )
        } catch (error: IllegalArgumentException) {
            echo(error.message)
            throw ProgramResult(5)
        }
        val files = FramesGenerator().generateAll(
            plan,
            chunks,
            account = parsed.account,
            themeAccount = resolvedTheme,
            themeRoles = themeRoles,
        )
        for ((relativePath, content) in files) {
            val target = outDir.resolve(relativePath)
            Files.createDirectories(target.parent)
            Files.writeString(target, content)
        }
        echo("frames: ${files.size} chunk files -> $outDir")
    }
}

class RenderVideoCommand : CliktCommand(name = "video") {
    override fun help(context: Context): String = "Render the final video through ffmpeg."

    private val script by argument("script").path()
    private val slug by option("--slug").required()
    private val narration by option("--narration").path().required().help("Path to the narration audio file.")
    private val outDir by option("--out-dir").path().required()
    private val chunkSize by option("--chunk-size").int().help("Render chunk size.")
    private val density by option("--density").int()
    private val draft by option("--draft").flag()
    private val final by option("--final").flag()
    private val themeAccount by option("--theme-account").help("Bundled theme account id.")
    private val resume by option("--resume").flag()
    private val json by option("--json").flag()

    override fun run() {
        val parsed = try {
            LegacyScriptReader().read(script)
        } catch (error: IllegalArgumentException) {
            echo(error.message)
            throw ProgramResult(5)
        }
        if (draft && final) {
            echo("--draft and --final cannot be used together")
            throw ProgramResult(2)
        }
        val resolvedDensity = density ?: if (draft) 3 else 4
        val resolvedSize = if (draft) "240x427" else "270x480"
        val outcome = try {
            RenderVideoService(Workspace.detect().root).renderVideo(
                RenderVideoRequest(
                    script = parsed,
                    slug = slug,
                    narrationWav = narration,
                    packageDir = outDir,
                    chunkSize = chunkSize ?: ChunkPlanner.DEFAULT_CHUNK_SIZE,
                    density = resolvedDensity,
                    size = resolvedSize,
                    themeAccount = themeAccount,
                    resume = resume,
                ),
            )
        } catch (error: IllegalArgumentException) {
            echo(error.message)
            throw ProgramResult(5)
        } catch (error: IllegalStateException) {
            echo(error.message)
            throw ProgramResult(1)
        }

        if (json) {
            echo(Json { prettyPrint = true; encodeDefaults = true }.encodeToString(outcome))
        } else {
            echo(
                "render: ${outcome.qa.slug} -> ${outDir.resolve("render.mp4")} " +
                    "(${outcome.plan.totalFrames} frames · QA ${if (outcome.qa.gate) "PASS" else "FAIL"})",
            )
        }

        if (!outcome.qa.gate) {
            throw ProgramResult(1)
        }
    }
}

class RenderStatusCommand : CliktCommand(name = "status") {
    override fun help(context: Context): String = "Resumable render status of a package (T29)."

    private val packageDir by argument("package-dir").path()
    private val json by option("--json").flag()

    override fun run() {
        val status = try {
            RenderStatusService().status(packageDir)
        } catch (error: IllegalArgumentException) {
            echo(error.message)
            throw ProgramResult(5)
        }

        if (json) {
            echo(
                Json { prettyPrint = true; encodeDefaults = true }
                    .encodeToString(status),
            )
        } else {
            echo("render status: ${status.state} -> ${status.packageDir}")
            for (chunk in status.chunks) {
                echo(
                    "- ${chunk.chunk}: Frames.kt ${if (chunk.framesFile) "yes" else "no"} " +
                        "· ${chunk.pngCount} PNGs",
                )
            }
            echo("- assembled: ${status.assembledFrames ?: "none"} frames")
            echo("- render.mp4: ${if (status.hasMp4) "${status.mp4Bytes} bytes" else "missing"}")
            status.report?.let { report ->
                echo(
                    "- report: slug=${report.slug} frames=${report.frames} " +
                        "duration=${report.durationS}s " +
                        "gate=${if (report.gate) "PASS" else "FAIL"} sha256=${report.sha256}",
                )
            }
            status.reportError?.let { echo("- report error: $it") }
        }

        if (status.reportError != null || status.state == "failed") {
            throw ProgramResult(1)
        }
    }
}

/**
 * `render gestor` (T29b) — per-package render states against the
 * manifest timeline: CURRENT only when QA passes, frames match and
 * the script sha is current. `--gate` exits 1 on BROKEN packages.
 */
class RenderGestorCommand : CliktCommand(name = "gestor") {
    override fun help(context: Context): String = "Per-package render currency states vs manifest timeline (T29b)."

    private val legacy by option("--legacy").path()
    private val pkg by option("--pkg").help("Limit to one package slug.")
    private val gate by option("--gate").flag()
    private val json by option("--json").flag()

    override fun run() {
        val payload = legacy ?: Workspace.detect().root
        val report = RenderGestorChecker().analyze(payload, pkg)
        val fails = report.findings.count { it.severity == "FAIL" }

        if (json) {
            echo(Json { prettyPrint = true; encodeDefaults = true }.encodeToString(report))
        } else {
            echo("# render_gestor (T29b) — render states")
            echo()
            echo(
                "Packages: ${report.packages} · CURRENT: ${report.current} · " +
                    "FAIL: $fails · AVISO: ${report.findings.size - fails}",
            )
            echo()
            for (state in report.states) {
                echo("- **${state.slug}**: ${state.state} — ${state.detail.take(100)}")
            }
            if (report.findings.isNotEmpty()) {
                echo()
                for (finding in report.findings) {
                    echo("- [${finding.severity}] ${finding.rule}: ${finding.detail}")
                }
            }
        }

        if (gate) {
            if (fails > 0) {
                echo()
                echo("GATE render_gestor: $fails FAIL")
                throw ProgramResult(1)
            }
            echo()
            echo("GATE render_gestor: OK (${report.current}/${report.packages} renders current)")
        }
    }
}
