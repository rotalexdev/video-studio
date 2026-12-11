# Parity: optimize (T35) — Phase 6 tool port

Objective: port legacy `scripts/optimizador.py` (publication optimizer crossing `metricas.csv` performance with publish-kit hashtags and publication hour) to Kotlin behind `video-studio optimize [--legacy <payload>] [--gate] [--json]`, with O0–O5 rules and suggestion thresholds matching the legacy tool.
Branch: `feat/parity-optimize`.
Test runner: Gradle + CI only.

## Specs

S1. **CSV parsing:** comment lines removed first; header-driven columns; at most one extra trailing column (the optional `hora`); `views` truncated via int(float), `retencion_pct` float. Extra columns (>1) or non-numeric values fail `O1-fila-malformada` with the filtered line number; missing CSV fails `O0-sin-csv`.
S2. **Groups/suggestions:** rows grouped by account×platform (account resolved from the publish-kit on disk, unknown slugs bucketed as `(unknown-account)`); with ≥10 total rows, a group's best-vs-worst slug hashtag difference (from `publish/publish-kit.json`, both non-empty and distinct) suggests the best set (`O3-hashtags` event), and with ≥3 timed rows per group the best average-retention `HH:00` bucket is suggested (`O4-horario` event). Fewer than 10 rows total → AVISO `O2-pocos-datos` and aggregates only; zero rows → AVISO `O5-sin-datos`.
S3. **Gate:** FAIL only from malformed rows or the missing CSV; suggestions are operator decisions. Exit 1 on FAIL with `--gate`.
S4. No regressions: full build matrix, parity and acceptance stay green.

## Tasks

| ID | Specs | Route | Status | Evidence |
|---|---|---|---|---|
| T1 | S1–S3 | inline | done | `PublicationOptimizer` + domain models + unit tests (suggestions, thresholds, CSV parsing/malformed lines, payload integration, O0) |
| T2 | S3 | inline | done | `optimize` command wired in `Main.kt` |
| T3 | S4 | inline | pending | CI green on PR; merge on green; main CI verified |

## Log

L1 (assistant): Tenth Phase 6 parity unit (WEEKLY stage). Also closes `parity-fatigue.md` T3 (PR #93; main CI 48885122219 success) and `parity-identity.md` T3 (PR #94; main CI 48887007797 success).
