package com.rotalex.videostudio.cli

import com.github.ajalt.clikt.core.CliktCommand
import com.github.ajalt.clikt.core.main
import com.github.ajalt.clikt.core.subcommands

fun main(args: Array<String>) {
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
    val audio = AudioCommand().subcommands(
        AudioModelsCommand(),
        AudioTtsCommand(),
        AudioDoctorCommand(),
        AudioInstallCommand(),
        AudioAsrCommand(),
        AudioBenchCommand(),
        AudioAlignCommand(),
    )
    val render = RenderCommand().subcommands(
        RenderPlanCommand(),
        RenderThemeCommand(),
        RenderFramesCommand(),
        RenderVideoCommand(),
        RenderStatusCommand(),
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
    VideoStudioCommand().subcommands(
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
        TuiCommand(),
    ).main(args)
}

class VideoStudioCommand : CliktCommand(name = "video-studio") {
    override fun run() = Unit
}
