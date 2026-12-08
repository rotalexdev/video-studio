# Render status command (Phase 3)

Objective: Add `render status <package-dir> [--json]` reporting the derived state of a render package from the artifacts on disk (chunk sources/PNGs, assembled index, MP4, QA report), read-only.
Branch: `feat/render-status`.
Delivery strategy: `ask-on-risk`.
Test runner: Gradle `test` (JUnit 5 + `kotlin.test`) via GitHub CI only; no toolchain is installed or run on the recovery machine.

## Specs

S1. "render plan/frames/video/status [--slug] [--density] [--chunk] [--resume]" (§10.1) and "`render_gestor.py` | T29b | Render manager | `render/manager` + `cli render status` | 3 | Resumable, lock." (§14 migration table). This unit ships the read-only status half: no lock and no resume execution (those belong to a later manager unit); nothing is written or deleted.
S2. Package layout is the one `RenderVideoService` produces: `frames/chunk-<NNN>/Frames.kt` plus rendered PNGs per chunk, assembled `frames/%05d.png` with `frames/index.json`, `render.mp4`, and `render_report.json` ("Writes `render_report.json` with `tool`, `version`, `slug`, `frames`, `durationS`, `fps`, `resolution`, `videoCodec`, `audioCodec`, `sha256`, `gate`, `items[]`", §13.8).
S3. Derived state precedence: a parseable QA report decides `passed`/`failed` by its `gate`; otherwise `encoded` (MP4 present), `assembled` (index present), `rendering` (any chunk PNG), `planned` (any `Frames.kt`), else `empty`. A malformed report is reported as `reportError` and does not mask the other artifacts.
S4. Exit codes follow §10.3: missing/non-directory package exits `5` (configuration/missing file); a failed gate or malformed report exits `1`; otherwise `0`.
S5. No build runs on the recovery machine (see Engram `policy/no-installs-this-machine`); verification is GitHub CI `gradlew build` on Ubuntu and Windows. Standing instruction: "sigue" (2026-12-08) — continue Phase 3 without stopping for non-problematic decisions.

## Tasks

| ID | Spec | Route | Status | Evidence |
|---|---|---|---|---|
| T1 | S3, S5 | inline | completed | RED run `47983193295` (unresolved `RenderStatusService`) |
| T2 | S2, S3 | inline | completed | Domain `RenderStatus`/`RenderChunkStatus` + `RenderStatusService` (commit `8b3e7c8`) |
| T3 | S1, S4 | inline | completed | CLI `render status <package-dir> [--json]` + registration + README (commit `8b3e7c8`) |
| T4 | S1–S5 | inline | completed | GREEN run `47983452838` Ubuntu+Windows first try at `8b3e7c8` |

## Log

L1 (user, verbatim, 2026-12-08): "sigue" — continue Phase 3 with the next unit (`render status`).
L2 (assistant): Explored first: `RenderVideoService`/`FrameAssembler` layout and the `RenderQaReport` shape are pinned, so status is a pure read derivation over them. Chose the state precedence in S3 and exit codes in S4; lock/resume from the legacy `render_gestor.py` row stay out of scope for this read-only unit and are recorded as later manager work.
L3 (assistant): Tests-first commit observed RED in CI run `47983193295` (unresolved `RenderStatusService`). Implementation in `8b3e7c8`: domain `RenderStatus`/`RenderChunkStatus`, engine `RenderStatusService` (chunk scan, `FrameIndex` count, typed report decode with `ignoreUnknownKeys`, malformed report → `reportError` without masking), CLI `render status` with human/JSON output and exit codes `5`/`1`/`0`. GREEN: CI run `47983452838`, `gradlew build` success on Ubuntu and Windows on the first run, including the 8 service tests covering every state, the malformed-report path, and the missing-directory failure. No local build was run per `policy/no-installs-this-machine`.
