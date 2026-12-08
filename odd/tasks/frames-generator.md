# Frames generator (Phase 3)

Objective: Add the §13.4 frames generator producing one Kotlin preview file per render chunk, plus `render frames` writing them to disk.
Branch: `feat/frames-generator`.
Delivery strategy: `ask-on-risk`.
Test runner: Gradle `test` (JUnit 5 + `kotlin.test`) via GitHub CI only; no toolchain is installed or run on the recovery machine.

## Specs

S1. "Generates one Kotlin file per chunk with: `@PreviewParameterProvider<Int>` yielding the chunk's frame indices; `@Preview(widthDp = 270, heightDp = 480, showBackground = true)` + `@PreviewParameter`; a `Scene` embedded as Kotlin data (cues, theme, account, assets) to avoid I/O at render time; import of `CardRegistry` and `SceneRenderer`." (§13.4) Each generated file is `chunk-<NNN>/Frames.kt` under the output directory.
S2. The embedded scene is derived from the `FramePlan` slice for the chunk: slug, account and theme account, and one cue per beat present in the chunk (beat id, on-screen card, on-screen text, stack, first/last frame). Strings are emitted as escaped Kotlin literals (quotes, backslashes, `$`, control characters), so generated sources are always syntactically safe to write.
S3. Determinism: same plan + chunk + scene inputs produce byte-identical files. A chunk that starts beyond the plan's last frame is a configuration error, never an empty file.
S4. CLI: `render frames <script.yaml> --slug <slug> --out-dir <dir> [--chunk-size <n>]` writes one `Frames.kt` per chunk and reports the count. Missing or malformed script and out-of-range chunk size exit `5`. The generated files reference `CardRegistry`/`SceneRenderer` types that land with the cards unit; they are not compiled by this module yet.
S5. No build runs on the recovery machine (see Engram `policy/no-installs-this-machine`); verification is GitHub CI `gradlew build` on Ubuntu and Windows. Continuation is standing instruction: "Hazlo, seguí y no pares a menos que sea necesario" (2026-12-07).

## Tasks

| ID | Spec | Route | Status | Evidence |
|---|---|---|---|---|
| T1 | S1–S3 | inline | completed | `FramesGenerator` deterministic source generation (commit `57f5e2f`) |
| T2 | S4 | inline | completed | `render frames` CLI + README (commit `57f5e2f`) |
| T3 | S1–S5 | inline | completed | RED run `47892349939`; GREEN run `47949056460` Ubuntu+Windows at `57f5e2f` |

## Log

L1 (user, verbatim, 2026-12-07): "sigue" — continue Phase 3 under the standing instruction "Hazlo, seguí y no pares a menos que sea necesario".
L2 (assistant): Scoped from PLAN §13.4 verbatim. The generated preview files will only compile once the cards unit defines `Scene`/`SceneCue`/`CardRegistry`/`SceneRenderer`; this unit pins the generated text contract now (package, imports, provider indices, preview annotations, embedded scene data) so the fast-compose runner unit can consume the files unchanged.
L3 (assistant): Tests-first commit observed RED in CI run `47892349939` (unresolved `FramesGenerator`; the run was interrupted by a server restart and resumed from the pushed RED commit without repeating it). Implementation in `57f5e2f`; GREEN: CI run `47949056460`, `gradlew build` success on Ubuntu and Windows. Tests pin the generated package/imports/preview annotations, provider indices 0–119, embedded scene cues with escaped literals (`\"`, `\$`, `\\`), generateAll chunk keys, determinism, and the beyond-plan chunk rejection. No local build was run per `policy/no-installs-this-machine`.
