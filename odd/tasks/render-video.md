# Render video integration (Phase 3)

Objective: Wire the Phase 3 pieces into one `render video` flow: frame plan → generated chunk sources → fast-compose renders → assembly → ffmpeg encode → QA report.
Branch: `feat/render-video`.
Delivery strategy: `ask-on-risk`.
Test runner: Gradle `test` (JUnit 5 + `kotlin.test`) via GitHub CI only; no toolchain is installed or run on the recovery machine.

## Specs

S1. "`render plan/frames/video/status`" command tree (§10). `render video <script.yaml> --slug <slug> --narration <wav> --out-dir <package-dir>` runs the whole chain in order and writes, under the package directory: `frames/chunk-<NNN>/Frames.kt` (generated sources), rendered chunk PNGs, assembled `frames/%05d.png` + `frames/index.json`, `render.mp4`, and `render_report.json`.
S2. Service contract: `RenderVideoService.renderVideo(request)` returns the plan, chunks, assembled frames, encode result, and QA report. QA failures do not throw — the outcome carries `qa.gate=false` and the CLI exits `1` after writing the report (the legacy farmrender exits 1 on QA fails after writing everything). Configuration problems (missing script/narration, invalid chunk size, missing binaries) fail before/without partial success claims: missing script or narration is exit `5`, provider/encoder failures exit `1`.
S3. Chunk execution is sequential by default (§13.3: do not parallelize chunks on the same machine by default). Each chunk renders into its own `chunk-<NNN>` directory, so a later resumable run can skip chunks whose PNG count already matches (§13.3 resumable rule is honored by the assembler's count validation, not silently assumed).
S4. No build runs on the recovery machine (see Engram `policy/no-installs-this-machine`); verification is GitHub CI `gradlew build` on Ubuntu and Windows with one scripted stub runner answering for fast-compose, ffmpeg, and ffprobe — no real rendering happens. Continuation is standing instruction: "Hazlo, seguí y no pares a menos que sea necesario" (2026-12-07).

## Tasks

| ID | Spec | Route | Status | Evidence |
|---|---|---|---|---|
| T1 | S1, S2 | inline | completed | `RenderVideoService` orchestration + outcome types (commit `36cded7`) |
| T2 | S2 | inline | completed | `render video` CLI + README (commit `36cded7`) |
| T3 | S1–S4 | inline | completed | RED run `47955311119`; GREEN run `47956017495` Ubuntu+Windows at `2265052` (fix `2265052`) |

## Log

L1 (user, verbatim, 2026-12-07): "sigue" — continue Phase 3 under the standing instruction "Hazlo, seguí y no pares a menos que sea necesario".
L2 (assistant): All Phase 3 pieces exist and are stub-verified individually (FramePlanner, FramesGenerator, FastComposeRunner, FrameAssembler, FfmpegEncoder, RenderQa, CaptionsBuilder, PublishKitBuilder, ThemeTokens). This unit is the integration: one service that runs them in PLAN §13 order and writes the package artifacts, with the QA gate deciding the exit code exactly like the legacy farmrender.
L3 (assistant): Tests-first commit observed RED in CI run `47955311119` (unresolved `RenderVideoService`). Implementation in `36cded7`; one test-compile fix followed in CI (`2265052`, stub runner as inner class to reach the PNG helper). GREEN: CI run `47956017495`, `gradlew build` success on Ubuntu and Windows. The end-to-end stub test writes `Frames.kt`, 120 assembled frames, `index.json`, `render.mp4`, and a passing `render_report.json`; the QA-failure test returns the outcome without throwing (CLI maps it to exit 1); missing narration is rejected before any runner call. No local build was run per `policy/no-installs-this-machine`.
