# Parity: dub plan (T36) — Phase 6 tool port

Objective: port legacy `scripts/dub_planner.py` (decides which slugs to dub into which languages from performance scores) to Kotlin behind `video-studio dub plan [--legacy <payload>] [--umbral <P50|P75|number>] [--gate] [--json]`.
Branch: `feat/parity-dubplan`.
Test runner: Gradle + CI only.

## Specs

S1. **Scores:** per slug from `metricas.csv` (positional columns slug/views/retention, comments and short/non-numeric rows skipped silently), `score = mean(retention) * log10(mean(views) + 1)`, all rounded to 1 decimal (banker's, like Python `round`).
S2. **Threshold:** `P50`/`P75` inclusive percentiles (CPython `statistics.quantiles(method='inclusive')` linear interpolation) or an explicit numeric score; anything else keeps 0.0 — exactly the legacy argument rules.
S3. **Plan:** candidates `pt-BR`, `en-US`, `es-419`; already-dubbed languages come from `guiones-dub/guion<base>-dub<lang>.yaml` with the legacy alias table (`ptbr`/`pt`→`pt-BR`, `enus`/`en`→`en-US`, `es419`→`es-419`, unknown codes pass through lowercased). States: `already-dubbed` (any current language, proposals still listed), `proposed`, `below-threshold`, `no-performance-data`. Findings: `D0-sin-datos` AVISO without metric rows, `D1-plan-listo` AVISO when proposals exist. Gate is informative (always OK).
S4. No regressions: full build matrix, parity and acceptance stay green.

## Tasks

| ID | Specs | Route | Status | Evidence |
|---|---|---|---|---|
| T1 | S1–S3 | inline | done | `DubPlanner` + domain models + unit tests (score math, percentile interpolation, threshold parsing, language aliases, plan states, payload run) |
| T2 | S3 | inline | done | `dub plan` command wired in `Main.kt` + manual inventory entry |
| T3 | S4 | inline | done | PR #105 squash `1ab4044`; main CI 48915753452 success |

## Log

L1 (assistant): Nineteenth Phase 6 parity unit. Also closes `parity-bio.md` T3 once its main CI is confirmed green.
