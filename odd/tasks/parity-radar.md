# Parity: radar metrics (T9) — Phase 6 tool port

Objective: port legacy `scripts/radar.py` (metrics loop: per-slug performance scores, format×account aggregates and next-batch recommendations) to Kotlin behind `video-studio radar metrics [--legacy <payload>] [--init] [--demo] [--json]`.
Branch: `feat/parity-radar`.
Test runner: Gradle + CI only.

## Specs

S1. **Parsing:** header-driven columns from `metricas/metricas.csv`; comment lines, blank lines and slug-less rows skipped; empty numerics count as zero; non-numeric rows are skipped (the legacy crashes on them — documented hardening deviation).
S2. **Scoring:** row score `views*retention/100 + 4*shares + 2*comments + likes`; per-slug totals with mean retention; format from the known style prefixes (shared `GuionStyles` catalog) else slug stem; account from the legacy suffixes (`feroz`/`diario`/`mental`), else `unknown`. Combos aggregate format×account sorted by score (stable, first-seen tie order). Recommendations: top combo priority, per-account first choice with prune/try tail, and the weak-retention (<40% with ≥1000 views) watch list.
S3. **Modes:** default reports over the real CSV (missing/empty exits 1 with guidance); `--init` creates the template only when absent; `--demo` runs the synthetic selftest in a temp directory (writes demo artifacts there only, verifies top slug/combo/row count, never touches the payload) with the legacy anchor assertions.
S4. No regressions: full build matrix, parity and acceptance stay green.

## Tasks

| ID | Specs | Route | Status | Evidence |
|---|---|---|---|---|
| T1 | S1–S2 | inline | done | `MetricsRadar` + domain models + unit tests (parsing tolerance, score formula, format/account derivation, aggregation, recommendations, demo anchors) |
| T2 | S3 | inline | done | `radar metrics` command wired in `Main.kt` + manual inventory entry (M1-exempt metrics reporter) |
| T3 | S4 | inline | done | PR #108 squash `0994b87`; main CI 48921530645 success |

## Log

L1 (assistant): Twenty-second Phase 6 parity unit (WEEKLY stage). Also closes `parity-dubbuild.md` T3 once its main CI is confirmed green.
