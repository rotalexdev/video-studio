package com.rotalex.videostudio.cli

import com.github.ajalt.clikt.core.CliktCommand
import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.core.main
import com.github.ajalt.clikt.core.subcommands

fun main(args: Array<String>) {
    videoStudioRoot().main(args)
}

/** The full command tree, shared by `main` and the manual inventory. */
fun videoStudioRoot(): CliktCommand {
    val config = ConfigCommand().subcommands(
        ConfigListCommand(),
        ConfigGetCommand(),
        ConfigSetCommand(),
        ConfigRemoveCommand(),
    )
    val format = FormatCommand().subcommands(
        FatigueCommand(),
    )
    val account = AccountCommand().subcommands(
        AccountListCommand(),
        AccountShowCommand(),
        AccountAddCommand(),
        AccountEditCommand(),
        AccountRemoveCommand(),
        AccountValidateCommand(),
        AccountExportCommand(),
        AccountImportCommand(),
        AccountCloneCommand(),
    )
    val script = ScriptCommand().subcommands(
        ScriptValidateCommand(),
        ScriptLintCommand(),
        ScriptAbCommand(),
        ScriptAdaptCommand(),
        ScriptCollisionCommand(),
    )
    val bible = BibleCommand().subcommands(
        BibleLintCommand(),
    )
    val board = BoardCommand()
    val status = StatusCommand()
    val pacing = PacingCommand()
    val calendar = CalendarCommand()
    val retention = RetentionCommand()
    val usage = UsageCommand()
    val series = SeriesCommand()
    val snapshot = SnapshotCommand()
    val identity = IdentityCommand()
    val playbook = PlaybookCommand()
    val optimize = OptimizeCommand()
    val manual = ManualCommand()
    val campaign = CampaignCommand()
    val vault = VaultCommand()
    val bio = BioCommand()
    val broll = BrollCommand()
    val recipe =
        RecipeCommand().subcommands(
            RecipeBuildCommand(),
            RecipeShowCommand(),
            RecipeListCommand(),
        )
    val learn =
        LearnCommand().subcommands(
            LearnEvaluateCommand(),
        )
    val bench =
        BenchCommand().subcommands(
            RenderBenchCommand(),
        )
    val dub = dubCommand()
    val skills = skillsCommand()
    val packageGroup = packageCommand()
    val mediakit = MediaKitCommand()
    val verify = verifyCommand()
    val audio = AudioCommand().subcommands(
        AudioModelsCommand(),
        AudioTtsCommand(),
        AudioDoctorCommand(),
        AudioInstallCommand(),
        AudioAsrCommand(),
        AudioBenchCommand(),
        AudioAlignCommand(),
        AudioProceduralCommand(),
    )
    val render = RenderCommand().subcommands(
        RenderPlanCommand(),
        RenderThemeCommand(),
        RenderFramesCommand(),
        RenderVideoCommand(),
        RenderStatusCommand(),
        RenderGestorCommand(),
    )
    val captions = CaptionsCommand().subcommands(
        CaptionsBuildCommand(),
    )
    val publish = PublishCommand().subcommands(
        PublishKitCommand(),
    )
    val covers = CoversCommand().subcommands(
        CoversBuildCommand(),
    )
    val posters = PostersCommand().subcommands(
        PostersBuildCommand(),
    )
    val voice = VoiceCommand().subcommands(
        VoiceListCommand(),
        VoiceShowCommand(),
        VoiceTestCommand(),
        VoiceCheckCommand(),
        VoiceProbeCommand(),
    )
    val qa = QaCommand().subcommands(
        QaAudioCommand(),
    )
    val pipeline = PipelineCommand().subcommands(
        PipelinePreRenderCommand(),
        PipelineDailyCommand(),
        PipelineWeeklyCommand(),
        PipelineAllCommand(),
    )
    val studio = StudioCommand().subcommands(
        StudioServeCommand(),
    )
    return VideoStudioCommand().subcommands(
        VersionCommand(),
        InitCommand(),
        DoctorCommand(),
        config,
        InspectCommand(),
        account,
        script,
        bible,
        board,
        status,
        pacing,
        format,
        calendar,
        retention,
        usage,
        series,
        snapshot,
        identity,
        playbook,
        optimize,
        manual,
        campaign,
        vault,
        bio,
        broll,
        recipe,
        learn,
        bench,
        dub,
        skills,
        packageGroup,
        mediakit,
        verify,
        pipeline,
        audio,
        qa,
        voice,
        render,
        captions,
        publish,
        covers,
        posters,
        ServeCommand(),
        studio,
        remoteCommand(),
        jobCommand(),
        radarCommand(),
        TuiCommand(),
    )
}

class VideoStudioCommand : CliktCommand(name = "video-studio") {
    override fun help(context: Context): String = "Video pipeline CLI: accounts, scripts, rendering and studio."

    override fun run() = Unit
}
