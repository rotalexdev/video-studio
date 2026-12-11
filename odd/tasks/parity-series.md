# Parity: series (T16) — Phase 6 tool port

Objective: port legacy `scripts/series_plan.py` (per-account series plan with episode state derived from disk, G1–G5 gates, new-script topic matching) to Kotlin behind `video-studio series [--legacy <payload>] [--nuevo <script>] [--gate] [--json]`, with rule ids, states derivation and the asymmetric token-overlap coefficient matching the legacy tool.
Branch: `feat/parity-series`.
Test runner: Gradle + CI only.

## Specs

S1. **States derived from disk:** `brief` (no slug) → `script` (slug present, no sha-current package) → `package` (sha-current package in `salidas/`) → `published` (flag + current package) / `published-no-package` (flag without one). Next episode = first `brief`.
S2. **Gates:** `G5-serie-con-eps` FAIL empty series; `G1-numeracion` FAIL numbering ≠ 1..n in file order; `G3-guion-existe` FAIL dangling `guion_slug`; `G2-paquete-vigente` FAIL published-no-package; `G4-colision-tema` AVISO when a brief topic's content-token overlap vs a matrix script topic ≥ 0.55.
S3. **Tokens/overlap:** legacy normalization (shared `normalizeLegacyText`) + stopword removal + length>2-or-numeric tokens; overlap = |A∩B|/|A| (asymmetric, first topic denominator, 0 on empty token sets).
S4. **CLI:** series read from `<payload>/fabrica-guiones/series/*.yml` (sorted, malformed skipped); scripts index from `guiones/guion*.yaml` with sha256 of file bytes. `--nuevo <script>` prints episode matches ≥ 0.55 and writes nothing. `--gate` exits 1 on FAIL.
S5. No regressions: full build matrix, parity and acceptance stay green.

## Tasks

| ID | Specs | Route | Status | Evidence |
|---|---|---|---|---|
| T1 | S1–S3 | inline | done | `SeriesPlanner` + domain models + unit tests (states, G1/G2/G3/G5, G4, tokens, overlap asymmetry, --nuevo matching, YAML parse) |
| T2 | S4 | inline | done | `series` command wired in `Main.kt` |
| T3 | S5 | inline | done | PR #91 squash `1457058`; main CI 48876143689 success |

## Log

L1 (assistant): Fifth Phase 6 parity unit (PRE-RENDER stage). Also closes `parity-retention.md` T3 (PR #89; main CI 48856702994 success) and `parity-usage.md` T3 once its main CI is confirmed.
