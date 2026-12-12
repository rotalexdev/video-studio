# Parity: collision (T15) — Phase 6 tool port

Objective: port legacy `scripts/anticolision.py` (pairwise topic-collision report over the official script corpus) to Kotlin behind `video-studio script collision [--legacy <payload>] [--nuevo <file>] [--umbral-aviso <x>] [--umbral-choque <x>] [--gate] [--json]`.
Branch: `feat/parity-collision`.
Test runner: Gradle + CI only.

## Specs

S1. **Metrics:** per pair, the maximum of four similarities — full-text difflib ratio (`redaccion`), content-token Jaccard (`vocabulario`), hook difflib ratio (`hook`) and topic-token Jaccard (`tema`) — with legacy first-max tie order; scores rounded to 3 decimals before threshold comparison.
S2. **Thresholds:** warning ≥ 0.42 and clash ≥ 0.55 by default (calibrated on the legacy matrix); `--nuevo <file>` appends the candidate script to the corpus with the legacy `NUEVO-` slug derivation. Pairs are reported sorted by descending similarity with same-account labels.
S3. **Outputs/gate:** writes `reportes/anticolision.{json,md}` in the legacy shape (`pares`/`choques`/`avisos`/`umbrales`) so the board keeps consuming it; `--gate` exits 1 on any clash. Missing `--nuevo` file exits 5 (legacy exits 1 — noted deviation consistent with the other Kotlin commands).
S4. No regressions: full build matrix, parity and acceptance stay green.

## Tasks

| ID | Specs | Route | Status | Evidence |
|---|---|---|---|---|
| T1 | S1–S2 | inline | done | `CollisionChecker` + domain models + unit tests (clone clash via redaccion, shared-hook clash, unrelated below threshold, custom thresholds, ordering, Jaccard edges) |
| T2 | S3 | inline | done | `script collision` command wired in `Main.kt` + manual inventory entry |
| T3 | S4 | inline | done | PR #115 squash `aa5ca33`; main CI 48967501222 success |

## Log

L1 (assistant): Twenty-eighth Phase 6 parity unit — the T15 tool whose absence was detected while scoping the pipeline runner (its PRE-RENDER step needs it). Also closes `parity-voiceprint.md` T3 once its main CI is confirmed green.
