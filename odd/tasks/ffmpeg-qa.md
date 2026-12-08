# Ffmpeg encoder + Render QA (Phase 3)

Objective: Add the §13.7 single-pass ffmpeg encoder and the §13.8 render QA gate, verified against a stub command runner (no ffmpeg exists on this machine).
Branch: `feat/ffmpeg-qa`.
Delivery strategy: `ask-on-risk`.
Test runner: Gradle `test` (JUnit 5 + `kotlin.test`) via GitHub CI only; no toolchain is installed or run on the recovery machine.

## Specs

S1. "`ffmpeg -y -framerate 30 -i frames/%05d.png -i narration.wav -c:v libx264 -preset medium -crf 18 -pix_fmt yuv420p -g 60 -c:a aac -b:a 192k -ar 48000 -shortest -movflags +faststart render.mp4`" (§13.7) — `yuv420p` mandatory, 48 kHz AAC, `-g 60` (2 s GOP). `--dry-run` prints/returns the exact command without executing it. Binary resolves from `FFMPEG_BIN` or PATH; a missing binary fails execution (dry-run still returns the plan with the literal `ffmpeg` program name).
S2. Render QA (§13.8) mirrors the legacy `farmrender/render_package.py` checks with their thresholds: video codec h264; exact fps (`r_frame_rate` == `30/1`); `nb_frames` == expected; video duration within 0.05 s of the narration; resolution 1080×1920; healthy bitrate (300 kb/s < bit_rate < 40 Mb/s); audio AAC 48 kHz; audio duration within 0.2 s; full decode (`ffmpeg -v error -i <mp4> -f null -`) clean; audio energy (`volumedetect` mean_volume > −60 dB). Probe command: `ffprobe -v error -print_format json -show_format -show_streams <mp4>`.
S3. The report carries `tool`, `version`, `slug`, `frames`, `durationS`, `fps`, `resolution`, `videoCodec`, `audioCodec`, `sha256` (of the mp4), `gate` (all checks pass), and `items[]` (`name`, `ok`, `detail`) — §13.8 field list with English item names.
S4. No build runs on the recovery machine (see Engram `policy/no-installs-this-machine`); verification is GitHub CI `gradlew build` on Ubuntu and Windows with a stub runner — neither ffmpeg nor ffprobe is executed. Continuation is standing instruction: "Hazlo, seguí y no pares a menos que sea necesario" (2026-12-07).

## Tasks

| ID | Spec | Route | Status | Evidence |
|---|---|---|---|---|
| T1 | S1 | inline | completed | `FfmpegEncoder` (exact argv, dry-run, output verification) (commit `43530f5`) |
| T2 | S2, S3 | inline | completed | `RenderQa` probe checks + report (commit `43530f5`) |
| T3 | S1–S4 | inline | completed | RED run `47953349009`; GREEN run `47953652683` Ubuntu+Windows at `43530f5` |

## Log

L1 (user, verbatim, 2026-12-07): "sigue" — continue Phase 3 under the standing instruction "Hazlo, seguí y no pares a menos que sea necesario".
L2 (assistant): Read PLAN §13.7–13.8 and the legacy `scripts/farmrender/render_package.py` QA section (checks, thresholds 0.05 s/0.2 s, bitrate 3e5–40e6, volumedetect mean > −60 dB) plus the golden `render_report.json` item list from `salidas/stat-rush-feroz/`. The legacy encoder does encode+mux in two passes; PLAN §13.7 prescribes the single-pass command above for Kotlin, so the encoder follows the PLAN argv while QA thresholds follow the legacy implementation. Neither ffmpeg nor ffprobe exists on this machine (`command not found` verified), so both are exercised only through the injectable `CommandRunner`.
L3 (assistant): Tests-first commit observed RED in CI run `47953349009` (unresolved `FfmpegEncoder`). Implementation in `43530f5`; GREEN: CI run `47953652683`, `gradlew build` success on Ubuntu and Windows. Stub tests pin the exact PLAN argv, dry-run without execution, missing-output failure, all ten QA checks on the happy path (report fields, SHA, gate), frame-count and low-energy failures, unreadable probe JSON, and the missing-ffprobe short-circuit. `WavAnalyzer.analyzeBytes()` was extracted so QA narration duration needs no temp file. No local build was run per `policy/no-installs-this-machine`.
