# Parity: pacing (T39) — Phase 6 tool port

Objective: port legacy `scripts/pacing.py` (structural pre-render retention-risk analysis, rules P1–P5) to Kotlin behind `video-studio pacing [--legacy <payload>] [--slug <slug>] [--gate] [--json]`, with rule ids, thresholds, score formula and wpm derivation matching the legacy tool.
Branch: `feat/parity-pacing`.
Test runner: Gradle + CI only.

## Specs

S1. **Rules (identical ids/thresholds):** P1 hook words over bible `max_words` (default 18) → FAIL `P1-hook-largo`; else estimated hook > 3.0 s at reference wpm → AVISO `P1-hook-estimado`. P2 non-monotonic/non-positive timeline → FAIL `P2-timeline-rota`; beat planned > 9 s → AVISO `P2-beat-largo`; no beats → FAIL `P2-sin-beats`. P3 > 60% numeric beats and style ≠ `stat-rush` → AVISO `P3-densidad`. P4 last beat role not CTA → AVISO `P4-cierre`. P5 first beat role outside the legacy opening-role set → AVISO `P5-hook-rol`. Score = max(0, 100 − 10·FAIL − 5·AVISO); risk low ≥ 90, medium ≥ 75, else high.
S2. **Reference wpm:** per-account average of `voz.wpm_est` over current packages whose script sha256 still matches `salidas/*/manifest.json` (malformed/stale skipped), rounded to 1 decimal; fallback 150.
S3. **Inputs/outputs:** scripts from `<payload>/fabrica-guiones/guiones/guion*.yaml` via the shared `LegacyScriptReader` + `BibleLintService.slugOf`; bible limit via the shared `AccountStore`; human output mirrors the legacy report header/findings, `--json` prints the typed report, `--gate` exits 1 on any FAIL. Missing scripts directory exits 5. Report files on disk are not written (same convention as `board`/`status`).
S4. No regressions: full build matrix, parity and acceptance stay green.

## Tasks

| ID | Specs | Route | Status | Evidence |
|---|---|---|---|---|
| T1 | S1–S2 | inline | done | `PacingAnalyzer` + domain models + unit tests (rules, wpm derivation, summary) |
| T2 | S3 | inline | done | `pacing` command wired in `Main.kt` |
| T3 | S4 | inline | done | PR #87 squash `08f6718`; main CI 48846231726 success |

## Log

L1 (assistant): First unit of the remaining Phase 6 parity backlog inventoried from PLAN §16.2 (~25 tools). Pacing picked first: PRE-RENDER stage, fully deterministic, no external services.
L2 (assistant): Also closes `odd/tasks/tui-actions.md` T3 here (PR #86 squash `2ec98bc`, main CI 48832401770 green).
