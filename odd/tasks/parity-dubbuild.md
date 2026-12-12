# Parity: dub build (T10) — Phase 6 tool port

Objective: port legacy `scripts/dub_build.py` (assemble a dub script from a reviewed translation JSON) to Kotlin behind `video-studio dub build <textos.json> [--legacy <payload>] [--json]`.
Branch: `feat/parity-dubbuild`.
Test runner: Gradle + CI only.

## Specs

S1. **Assembly:** the base script keeps style/account/duration/timing/on_screen/broll_cue; each beat takes the translated `on_text`/`voz` and the translated role when present; `voz_wpm` defaults to 155. The output declares the `dub:` block (language, base script, base sha256, pending voice) and lives under `guiones-dub/` with the legacy `<stem>-dub<lang>.yaml` naming (language lowercased, dash removed).
S2. **Validation:** translation beats must match the base beat ids exactly — missing beats and unknown beats fail with the sorted id lists. Malformed JSON or missing required fields (`idioma`, `base_guion`, `tema`, per-beat `on_text`/`voz`) fail with structured messages. Invalid input exits 5 (legacy exits 1 after printing `[fail]`; noted deviation consistent with the other Kotlin commands).
S3. **Overflow warnings:** `on_text` longer than 1.2× the base triggers a card-review warning; voice longer than 1.35× the base triggers a TTS-overflow warning, with legacy percentages (banker's rounding).
S4. No regressions: full build matrix, parity and acceptance stay green.

## Tasks

| ID | Specs | Route | Status | Evidence |
|---|---|---|---|---|
| T1 | S1–S3 | inline | done | `DubBuilder` + domain model + unit tests (parsing, missing/extra beats, assembly shape, overflow thresholds, naming) |
| T2 | S2–S3 | inline | done | `dub build` command wired in `Main.kt` + manual inventory entry (M1 exempt like the legacy SIN_GATE_OK) |
| T3 | S4 | inline | done | PR #106 squash `5bed6c1`; main CI 48917221127 success |

## Log

L1 (assistant): Twentieth Phase 6 parity unit, sibling of the T36 planner. Also closes `parity-bio.md` T3 (PR #103; main CI 48911534165 success).
