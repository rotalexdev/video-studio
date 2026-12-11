# Parity: retention (T27) — Phase 6 tool port

Objective: port legacy `scripts/retencion.py` (per-second retention curves mapped onto script beats, worst-beat + per-role editing suggestion) to Kotlin behind `video-studio retention [--legacy <payload>] [--gate] [--json]`, with rule ids, thresholds and mapping semantics matching the legacy tool.
Branch: `feat/parity-retention`.
Test runner: Gradle + CI only.

## Specs

S1. **Parsing:** rows `segundo,retencion_pct`; blank lines, `#` comments and the `segundo` header are skipped; unparsable rows fail `R3-formato` and are skipped; seconds are `int(float(x))`; the curve is sorted by second. No valid rows → FAIL `R3-vacio`.
S2. **Mapping:** each second maps to the first beat with `t_in <= s < t_out`; the last beat also closes on exactly `t_out`. Per-beat drop = first − last pct inside the window (beats without seconds report nulls). Drop > 20.0 points → AVISO `R2-drop-fuerte` with the legacy role-keyword suggestion (hook, dato, mito, cta, verdad, turn, tension, in that order; generic fallback). Worst beat = max rounded drop (first wins ties). Unknown slug → FAIL `R1-slug-roto`.
S3. **Run:** zero CSVs → single AVISO `R0-sin-datos` (absence of data is not breakage; gate still passes). `--gate` exits 1 on any FAIL. Curves read from `<payload>/fabrica-guiones/metricas/retencion/<slug>.csv`; beats resolved by metrics slug via the shared `LegacyScriptReader` + `BibleLintService.slugOf`.
S4. No regressions: full build matrix, parity and acceptance stay green.

## Tasks

| ID | Specs | Route | Status | Evidence |
|---|---|---|---|---|
| T1 | S1–S2 | inline | done | `RetentionAnalyzer` + domain models + unit tests (mapping, boundary 20.0, malformed rows, suggestions, R0/R1/R3) |
| T2 | S3 | inline | done | `retention` command wired in `Main.kt` |
| T3 | S4 | inline | done | PR #89 squash `c126661`; main CI 48856702994 success |

## Log

L1 (assistant): Third Phase 6 parity unit (DAILY stage). Also refreshes T3 rows in `parity-pacing.md` (PR #87) and `parity-calendar.md` (PR #88) once their main CIs are confirmed green.
