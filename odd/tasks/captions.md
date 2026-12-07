# Captions builder (Phase 3)

Objective: Add the captions builder generating the legacy caption artifacts (`captions.srt`, `captions.ass`, `subs-beats.srt`, `subs-beats.vtt`) from a script's planned beat windows.
Branch: `feat/captions`.
Delivery strategy: `ask-on-risk`.
Test runner: Gradle `test` (JUnit 5 + `kotlin.test`) via GitHub CI only; no toolchain is installed or run on the recovery machine.

## Specs

S1. "`render/captions`: `captionkit` port (word-level karaoke). Generates `captions.ass`, `captions.srt`, `subs-beats.srt`, `subs-beats.vtt`." (§13.10) Beat cues are one per script beat (planned `t_in`→`t_out` window, voice text, wrapped at 42 columns as the legacy subs do); word cues split each beat's words evenly over its window (the deterministic planned timing available before any alignment pass) and group up to 3 words per karaoke line, uppercased as the legacy captions are.
S2. Formats mirror the legacy artifacts in `salidas/`: SRT numbered cues with `HH:MM:SS,mmm`; VTT with `WEBVTT` header and `HH:MM:SS.mmm`; ASS with the legacy header (`PlayResX: 1080`, `PlayResY: 1920`, `WrapStyle: 2`), the `CK` style line (Anton 80, legacy slam/dark colors as defaults), and one Dialogue per word group with `{\kf<centiseconds>}` per word karaoke fills.
S3. Timestamps are computed from total milliseconds/centiseconds integers (round-half-even via `kotlin.math.round`), so 3661.2345 s formats as `01:01:01,234` / `1:01:01.23` with no float dust.
S4. CLI: `captions build <script.yaml> --out-dir <dir>` writes the four files and reports cue counts. Missing or malformed script exits `5`. Theme/preset selection from account styling lands in the theme unit; this unit uses the legacy slam/dark defaults documented in the artifact header.
S5. No build runs on the recovery machine (see Engram `policy/no-installs-this-machine`); verification is GitHub CI `gradlew build` on Ubuntu and Windows. Continuation is standing instruction: "Hazlo, seguí y no pares a menos que sea necesario" (2026-12-07).

## Tasks

| ID | Spec | Route | Status | Evidence |
|---|---|---|---|---|
| T1 | S1–S3 | inline | completed | `CaptionsBuilder` (beat/word cues, SRT/VTT/ASS writers) (commit `1fa2c03`) |
| T2 | S4 | inline | completed | `captions build` CLI + README (commit `1fa2c03`) |
| T3 | S1–S5 | inline | completed | RED run `47876798444`; GREEN run `47879091385` Ubuntu+Windows at `1fa2c03` |

## Log

L1 (user, verbatim, 2026-12-07): "sigue" — continue Phase 3 under the standing instruction "Hazlo, seguí y no pares a menos que sea necesario".
L2 (assistant): Read the legacy artifacts in `salidas/stat-rush-feroz/`: `subs-beats.srt/.vtt` are per-beat cues with 42-column wrapped voice text; `captions.srt` groups 2–3 uppercase words per timed line; `captions.ass` uses one Dialogue per word group with `{\kf<centiseconds>}` fills, style `CK` Anton 80, 1080×1920. Word timings in the legacy artifacts come from real-audio alignment; this unit uses the deterministic planned windows (even word split per beat, the same convention as the mock aligner) and documents that as the generation source.
L3 (assistant): Tests-first commit observed RED in CI run `47876798444` (unresolved `CaptionsBuilder`). Implementation in `1fa2c03`; GREEN: CI run `47879091385`, `gradlew build` success on Ubuntu and Windows. Exact-format tests pin beat/word cue windows, 42-column wrapping, SRT/VTT timestamps (including the 01:01:01,234 case), and the ASS header plus per-word `{\kf28}` fills for the fixture script. No local build was run per `policy/no-installs-this-machine`.
