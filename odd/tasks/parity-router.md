# Parity: router (T33) — Phase 6 tool port

Objective: port legacy `scripts/enrutador.py` (deterministic routing of radar snapshot ideas to series episodes, script reinforcements or the brief pool) to Kotlin behind `video-studio radar route [--legacy <payload>] [--ep-threshold <x>] [--ref-threshold <x>] [--gate] [--json]`.
Branch: `feat/parity-router`.
Test runner: Gradle + CI only.

## Specs

S1. **Matching:** symmetric Jaccard over content tokens (shared legacy normalization; idea text = title + snippet head 400 chars, episode text = tema + angulo, script text = tema + first-beat voice). Scores rounded to 3 decimals before comparison, exactly like the legacy tool. Episode wins at ≥ `--ep-threshold` (default 0.22) including ties over scripts; otherwise script reinforcement at ≥ `--ref-threshold` (default 0.30); otherwise pool with score 0. Taken episodes (with `guion_slug`) carry the reinforcement note. Ties keep the first destination in disk order.
S2. **Inputs/findings:** latest `radar/*_resultados.json` snapshot (missing → FAIL `E1-sin-radar`, unreadable → FAIL `E2-radar-roto`); malformed series files → FAIL `E3-serie-rota` each; >85% pooled ideas → AVISO `E4-pool-grande`. The tool never edits series or scripts.
S3. **Gate:** exit 1 on FAIL findings with `--gate`.
S4. No regressions: full build matrix, parity and acceptance stay green.

## Tasks

| ID | Specs | Route | Status | Evidence |
|---|---|---|---|---|
| T1 | S1–S2 | inline | done | `IdeaRouter` + domain models + unit tests (Jaccard symmetry, ep/reinforcement/pool decisions, tie + taken note, thresholds, payload E1/E2/E3/E4) |
| T2 | S3 | inline | done | `radar route` command wired in `Main.kt` + manual inventory entry |
| T3 | S4 | inline | done | PR #99 squash `5f5f1a1`; main CI 48900997611 success |

## Log

L1 (assistant): Thirteenth Phase 6 parity unit. Also closes `parity-manual.md` T3 once its main CI is confirmed green.
