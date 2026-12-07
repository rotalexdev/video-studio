# Render plan (Phase 3)

Objective: Add the deterministic frame plan and chunk planner (§13.2–13.3) plus `render plan`, so a script can be turned into the exact frame/chunk layout the render stages will consume.
Branch: `feat/render-plan`.
Delivery strategy: `ask-on-risk`.
Test runner: Gradle `test` (JUnit 5 + `kotlin.test`) via GitHub CI only; no toolchain is installed or run on the recovery machine.

## Specs

S1. "`totalFrames = round(durationS * 30)`; `framesPerBeat = round(beatDurationS * 30)`; the last beat absorbs rounding; `hookFrames <= 90`; each frame has `index`, `t = index / 30.0`, `beatId`, `cueStates[]`; the plan is deterministic." Beat boundaries are cumulative (`round(t_out * 30)` clamped monotonic, last boundary forced to `totalFrames`) so per-beat counts always sum to the total and the last beat absorbs rounding residue. Duration falls back to the last beat's `t_out`, then 0.
S2. Chunking (§13.3): default size 120 frames, valid range 60–240 (outside → configuration error); chunks are sequential `chunk-000…` ranges with exact frame counts, resumable by identity (index/start/count) in later units. No parallel chunk execution is implied.
S3. CLI: `render plan <script.yaml> --slug <slug> [--chunk-size <n>] [--json]` reads the legacy script shape, builds the plan, and prints plan/chunk summaries or the full JSON plan. Missing or malformed script and out-of-range chunk size exit `5`.
S4. No rendering happens in this unit: no Compose, no fast-compose, no ffmpeg, no downloads. Frame generation and the fast-compose runner land in later Phase 3 units.
S5. No build runs on the recovery machine (see Engram `policy/no-installs-this-machine`); verification is GitHub CI `gradlew build` on Ubuntu and Windows. Continuation is standing instruction: "Hazlo, seguí y no pares a menos que sea necesario" (2026-12-07).

## Tasks

| ID | Spec | Route | Status | Evidence |
|---|---|---|---|---|
| T1 | S1, S2 | inline | completed | Domain `FramePlan`/`FrameChunk` + `FramePlanner`/`ChunkPlanner` (commit `8037cd9`) |
| T2 | S3 | inline | completed | `render plan` CLI + README (commit `8037cd9`) |
| T3 | S1–S5 | inline | completed | RED run `47872655525`; GREEN run `47873845044` Ubuntu+Windows at `8037cd9` |

## Log

L1 (user, verbatim, 2026-12-07): "sigue" — continue Phase 3 under the standing instruction "Hazlo, seguí y no pares a menos que sea necesario".
L2 (assistant): Scoped from PLAN §13.2–13.3 and the invariant `FPS = 30`, `SPF = 800` with audio as the duration truth (§3). The legacy `concept-drop` script windows (0–2.5–11.267–19.433–25.167–30 s) give the golden boundary case: 900 frames, hook 75 ≤ 90, last beat absorbing rounding. Real rendering (fast-compose/ffmpeg binaries) stays out: this machine must not install toolchains, and PLAN §13.4+ lands in later units.
L3 (assistant): Tests-first commit observed RED in CI run `47872655525` (unresolved `FramePlanner`). Implementation in `8037cd9`; GREEN: CI run `47873845044`, `gradlew build` success on Ubuntu and Windows. Golden boundaries reproduce exactly (75/263/245/172/145 = 900, hook 75), non-monotonic beat ends clamp with the last beat absorbing to the total, and chunk ranges/sizes are pinned (default 120, valid 60–240). No local build was run per `policy/no-installs-this-machine`.
