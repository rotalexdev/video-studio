# Script validate (Phase 1)

Objective: Add `script validate` to the CLI, porting the legacy `guionstyles` `validate()` contract so the 6 official scripts validate with the same checks and outcomes as the legacy.
Branch: `feat/script-validate`.
Delivery strategy: `ask-on-risk`.
Test runner: Gradle `test` (JUnit 5 + `kotlin.test`) via GitHub CI only; no toolchain is installed or run on the recovery machine.

## Specs

S1. "`script validate` on the 6 scripts matches the legacy." The 6 official `guiones/*.yaml` files from the recovered legacy payload must each validate `ok` with the same check ids as `guionstyles` `validate()`: `cobertura`, `hook-ventana`, `hook-punch`, `duracion`, `on-screen`, `voz-densa`, `voz-muerta`, `oraciones`, `higiene`, `broll`, plus `cta` only when the style requires it, plus the single `estilo` failure check for an unknown style.
S2. Script format is the legacy §9.4 shape: `estilo`, `cuenta`, `duracion`, `voz_wpm`, `tema`, `beats[]` with `id`, `rol`, `t_in`, `t_out`, `on_screen`, `on_text`, `voz`, `broll_cue`. The reader maps it to the canonical domain `Script`/`Beat` (English property names) without modifying the legacy files.
S3. Style catalog data is ported from `guionstyles` STYLES as used by `validate()`: duration ranges `story-turn` 22–42 (`cta` suave), `myth-tear` 20–34 (obligatorio), `stat-rush` 20–34 (obligatorio), `method-steps` 26–44 (obligatorio), `objection-chat` 20–34 (obligatorio), `concept-drop` 24–40 (suave), and the per-beat `broll` flags by beat index.
S4. Constants and thresholds match the legacy: FPS 30 frame tolerance, hook ≤ 3.0 s, hook first sentence ≤ 12 words, sentences ≤ 16 words, voice density band 0.72–1.18 × `voz_wpm` (default 155), hygiene = no emoji and no all-caps voice-over, CTA regex on the last beat voice when the style requires it.
S5. CLI: `script validate <path> [--gate] [--json]`. Missing or malformed files exit `5`; `--gate` exits `1` when any check fails; `--json` prints one JSON object. Authored artifacts and CLI output are English.
S6. No build runs on the recovery machine (see Engram `policy/no-installs-this-machine`); verification is GitHub CI `gradlew build` on Ubuntu and Windows for the pull request.

## Tasks

| ID | Spec | Route | Status | Evidence |
|---|---|---|---|---|
| T1 | S2 | inline | completed | Domain `Script`/`Beat` + `LegacyScriptReader` in commit `92adb6c` |
| T2 | S1, S3, S4 | inline | completed | `GuionStyles` catalog + `ScriptValidator` port in commit `92adb6c` |
| T3 | S5 | inline | completed | `script validate [--gate] [--json]` CLI + README in commit `92adb6c` |
| T4 | S1–S5 | inline | completed | RED run `47731212834` (unresolved references, expected); GREEN run `47732141597` Ubuntu+Windows at `df037e5` |

## Log

L1 (user, verbatim, 2026-12-07): "Sigue" — approves continuing with the rest of Phase 1 proposed after merging PRs #1 and #2: "`script validate` sobre los 6 guiones, `board`, `pipeline --dry-run` y `doctor` D1–D8". This feature document covers the first bounded unit, `script validate`; the remaining items stay for later units.
L2 (assistant): Verified the expected parity outcome with the original engine: all 6 official scripts pass `guionstyles` `validate()` (`ok=true`, 10 checks for `suave` styles and 11 for `obligatorio` styles) after mapping `t_in`/`t_out` to the engine's `tIn`/`tOut`. The legacy YAML keys stay Spanish (§9.4); the domain model uses English property names.
L3 (assistant): Tests-first commit `1ea93af` observed RED in CI run `47731212834` (unresolved `Beat`/`Script`/`ScriptValidator`). Implementation in `92adb6c` first failed CI run `47731843254` because `core/engine` lacked the serialization plugin (`LegacyScriptFile.serializer` unresolved); fixed in `df037e5` by applying `kotlin.serialization` and adding `kotlinx-serialization-core` + `kaml` to `core/engine`. GREEN: CI run `47732141597`, `gradlew build` success on Ubuntu and Windows. The 6 official fixtures are byte-identical to the recovered payload copies.
L4 (assistant): No local build was run on the recovery machine per `policy/no-installs-this-machine`; all verification ran in GitHub CI. Differential check exception: the CLI harness is not unit-tested, so existing commands sharing `Main.kt` are covered by compilation plus the existing CLI test suite in CI, not by an old-vs-new CLI run on this machine.
