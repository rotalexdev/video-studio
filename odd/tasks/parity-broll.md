# Parity: broll (T19) — Phase 6 tool port

Objective: port legacy `scripts/broll_banco.py` (deterministic b-roll bank suggestions + coverage) to Kotlin behind `video-studio broll [--legacy <payload>] [--guion <file>] [--gate] [--cobertura-min <pct>] [--json]`.
Branch: `feat/parity-broll`.
Test runner: Gradle + CI only.

## Specs

S1. **Defined cue:** a beat is defined when `broll_cue` is non-blank and not a legacy placeholder (`a definir`, `a-definir`, `a_definir`, `pendiente`, `tbd`, `nada`, `definir`, case-insensitive). Coverage = defined/total beats (100.0 on an empty corpus).
S2. **Suggestion:** first role rule whose normalized name prefixes the normalized beat role (file order), up to 2 search terms plus the style context term; empty result falls back to the full generic list while keeping the matched origin. Note joins role/style/account notes; avoid list comes from the account rule. Duration prefers the manifest `per_beat` measure, else the planned window (a 0..0 window counts as unplanned, since the script model cannot distinguish missing times from zero — documented deviation).
S3. **Outputs:** coverage line, pending beats with suggestions and durations, shopping list grouped by shared search terms (longest total seconds first, then terms). `--guion` scans a single file (slug = file stem, like the legacy). `--gate` exits 1 when coverage < `--cobertura-min` (default 60). A missing bank file exits 5 with a clear error. Nothing writes scripts.
S4. No regressions: full build matrix, parity and acceptance stay green.

## Tasks

| ID | Specs | Route | Status | Evidence |
|---|---|---|---|---|
| T1 | S1–S2 | inline | done | `BrollAdvisor` + domain models + unit tests (cue placeholders, layered suggestion, generic fallback, durations, coverage, shopping groups, bank parsing, manifest index) |
| T2 | S3 | inline | done | `broll` command wired in `Main.kt` + manual inventory entry |
| T3 | S4 | inline | done | PR #104 squash `c3a001e`; main CI 48913590120 success |

## Log

L1 (assistant): Eighteenth Phase 6 parity unit. Also closes `parity-adapt.md` T3 and `parity-bio.md` T3 once their main CIs are confirmed green.
