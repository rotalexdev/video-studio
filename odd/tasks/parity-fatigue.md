# Parity: format fatigue (T43) — Phase 6 tool port

Objective: port legacy `scripts/fatiga_formato.py` (weekly format-fatigue detector over the visible calendar plan) to Kotlin behind `video-studio format fatigue [--legacy <payload>] [--racha <n>] [--gate] [--json]`, with F0–F4 rules matching the legacy tool.
Branch: `feat/parity-fatigue`.
Test runner: Gradle + CI only.

## Specs

S1. **Input:** `reportes/calendario.json` read tolerantly in both shapes — legacy `{plan: [{fecha, cuenta, slug}]}` and the Kotlin calendar command output `{entries: [{date, account, slug}]}`. Missing file → FAIL `F0-sin-calendario`; unreadable JSON/shape → FAIL `F0-calendario-roto`. Styles come from the official scripts (`estilo`, fallback slug stem before the last dash); unknown slugs use the legacy `?` style.
S2. **Rules:** `F1-semana-monotona` AVISO when an account posts one style in 2+ videos of an ISO week; `F2-racha` AVISO for a consecutive same-style run ≥ `--racha` (default 3) listing the styles the account has not used; `F3-estancamiento` AVISO when an account with ≥3 slots uses a single style; `F4-rotacion-sana` AVISO when a non-empty plan has no other findings.
S3. **Gate:** only F0 FAILs fail the gate (fatigue is advice). Exit 1 on FAIL with `--gate`.
S4. No regressions: full build matrix, parity and acceptance stay green.

## Tasks

| ID | Specs | Route | Status | Evidence |
|---|---|---|---|---|
| T1 | S1–S2 | inline | done | `FormatFatigueAnalyzer` + domain models + unit tests (F1/F2/F3/F4, thresholds, both calendar shapes, F0) |
| T2 | S3 | inline | done | `format fatigue` command wired in `Main.kt` |
| T3 | S4 | inline | done | PR #93 squash `3408dc4`; main CI 48885122219 success |

## Log

L1 (assistant): Seventh Phase 6 parity unit (WEEKLY stage). Also closes `parity-series.md` T3 (PR #91; main CI 48876143689 success).
