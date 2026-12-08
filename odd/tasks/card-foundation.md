# Card foundation (Phase 3)

Objective: Define the card system foundation — `Scene`/`SceneCue` domain types, the 35-card `CardRegistry` specs, cue validation, and a pure `SceneRenderer` frame resolver — ahead of the Compose card implementations.
Branch: `feat/card-foundation`.
Delivery strategy: `ask-on-risk`.
Test runner: Gradle `test` (JUnit 5 + `kotlin.test`) via GitHub CI only; no toolchain is installed or run on the recovery machine.

## Specs

S1. "`render/cards` (…) 35 Compose cards + registry" (§13.9 table) and "Each card has a `CardSpec` (id, category, parameters, text slots, minimum/maximum duration) and a pure `@Composable`." (§13.9) The registry carries all 35 legacy card ids with their categories: bg (1), camera (1), data (8), emphasis (4), host (4), narrative (7), text (6), transition (4). Text-slot metadata marks which cards consume on-screen text.
S2. `Scene` is the embedded render input the frames generator emits: slug, account, theme account, and cues (beat id, on-screen card, on-screen text, stack, first/last frame). This is the same shape `FramesGenerator` already writes into generated sources.
S3. Validation: a cue is valid when its on-screen card exists in the registry, every stack entry exists, and cards that consume text have non-blank on-screen text. Unknown cards, unknown stack entries, missing on-screen, and missing required text are reported as errors naming the beat — never silently dropped.
S4. `SceneRenderer` resolves a frame index to its cue (beat, card, text, stack) as a pure function of the scene — the deterministic core the Compose renderer will call per frame (`cards are pure functions of t`, §13.4). Frames outside every cue resolve to no beat/card instead of throwing.
S5. No build runs on the recovery machine (see Engram `policy/no-installs-this-machine`); verification is GitHub CI `gradlew build` on Ubuntu and Windows. This unit has no CLI surface (the posters unit runs in parallel on disjoint files). Continuation is standing instruction: "Hazlo, seguí y no pares a menos que sea necesario" (2026-12-07), with parallel work requested by the user this turn.

## Tasks

| ID | Spec | Route | Status | Evidence |
|---|---|---|---|---|
| T1 | S1, S2 | inline | completed | Domain `CardSpec`/`Scene`/`SceneCue` + 35-card registry (commit `a02dcf7`) |
| T2 | S3, S4 | inline | completed | Cue validation + pure frame resolver (commit `a02dcf7`) |
| T3 | S1–S5 | inline | completed | RED run `47960583049`; GREEN run `47960899747` Ubuntu+Windows at `a02dcf7` |

## Log

L1 (user, verbatim, 2026-12-07): "Bueno seguimos entonces y sin parar y si es posible hacer cosas en paralelo" — continue Phase 3, without stopping, in parallel where possible.
L2 (assistant): Launched the posters/covers unit as a delegated worker on disjoint edit surfaces (`Posters.kt`, `render/posters/`, `PostersCommands.kt`), while this foundation unit runs inline on `feat/card-foundation` (domain `Cards.kt`, engine `CardRegistry.kt`, tests) with no CLI/Main/README changes to avoid stomping the worker. Registry contents come from PLAN §13.9 verbatim; per-card parameter lists from the cuelib sources are refined by the cards implementation units, so `textSlots` here is the honest minimum (which cards consume on-screen text).
L3 (assistant): Tests-first commit observed RED in CI run `47960583049` (unresolved `CardRegistry`). Implementation in `a02dcf7` (domain `Cards.kt` plus engine `CardRegistry.kt` with `SimpleSceneRenderer`); GREEN: CI run `47960899747`, `gradlew build` success on Ubuntu and Windows, first try. The 35 specs cover exactly the eight PLAN categories with unique ids; validation reports unknown cards/stack entries, missing on-screen, and missing required text per beat; the pure renderer resolves frames inside cues and null beat/card outside them. Work ran in an isolated git worktree (`wt-card-foundation`) while the posters worker held the main tree on `feat/posters`, so neither side's files were touched. No local build was run per `policy/no-installs-this-machine`.
