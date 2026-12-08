# Render stack overlays (Phase 3)

Objective: Draw a cue's stacked cards as layers above its main card in `SceneRenderer`, in order, instead of ignoring `cue.stack`.
Branch: `feat/render-stack`.
Delivery strategy: `ask-on-risk`.
Test runner: Gradle `test` (JUnit 5 + `kotlin.test`) via GitHub CI only; no toolchain is installed or run on the recovery machine.

## Specs

S1. "`SceneCue` (… `stack` …)" — domain cue carries stacked card ids; the engine registry already validates them ("unknown stack card" errors). Rendering must draw main card first, then each stack entry in order, all sharing the cue's beat/text. Known v1 limit recorded in `render-cards` L3: "stack overlays are validated by the engine registry but not drawn yet".
S2. Layer resolution stays pure and testable: `SceneRenderer.layers(scene, frameIndex)` returns the main cue followed by one copied cue per stack entry (same beat/text, empty nested stack), and an empty list outside every cue or when `onScreen` is null (quiet stage).
S3. Unknown stacked ids fail loudly through the existing dispatch (`IllegalStateException`, §13.5 "never silenced"); no fallback drawing.
S4. No build runs on the recovery machine (see Engram `policy/no-installs-this-machine`); verification is GitHub CI `gradlew build` on Ubuntu and Windows. Standing instruction: "sigue" (2026-12-08).

## Tasks

| ID | Spec | Route | Status | Evidence |
|---|---|---|---|---|
| T1 | S2, S4 | inline | completed | RED run `48026500565` (unresolved `SceneRenderer.layers`) |
| T2 | S1, S3 | inline | completed | `SceneRenderer.layers` + layered `Box` drawing (commits `68052c8`, import fix `04255dd`) |
| T3 | S1–S4 | inline | completed | GREEN run `48027082181` Ubuntu+Windows at `04255dd` |

## Log

L1 (user, verbatim, 2026-12-08): "sigue" — continue Phase 3 with the next gap (stack overlays).
L2 (assistant): Explored first: `cue.stack` is already carried end-to-end (planner → generator → domain) and validated by the engine registry; only the renderer ignored it. Chose a pure `layers()` resolution so ordering is unit-testable without a Compose UI test runtime; drawing then layers each resolved cue in a `Box` in order. Full-frame opaque cards will cover what is below them — layering semantics are correct regardless, and per-card transparency refinements belong to later card-polish work.
L3 (assistant): Tests-first commit observed RED in CI run `48026500565` (unresolved `layers`). Implementation in `68052c8` (`SceneRenderer.layers` + layered `Box`, dispatch KDoc updated); first CI run `48026768271` failed on a missing `Modifier` import, fixed in `04255dd`. GREEN: CI run `48027082181`, `gradlew build` success on Ubuntu and Windows, including the layer-resolution tests (main→stack order, shared beat/text, empty nested stacks, empty outside cues/without main card). No local build was run per `policy/no-installs-this-machine`.
