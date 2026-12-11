# Parity: calendar (T23) — Phase 6 tool port

Objective: port legacy `scripts/calendario.py` (publication calendar over sha-ready packages) to Kotlin behind `video-studio calendar [--legacy <payload>] [--desde <date>] [--todos] [--gate] [--json]`, with planning rules, findings and default start date matching the legacy tool.
Branch: `feat/parity-calendar`.
Test runner: Gradle + CI only.

## Specs

S1. **Planning:** a script is ready when a `salidas/*/manifest.json` records its file sha256 (first match in sorted folder order wins). Per account, ready videos fill consecutive days from the start date (one per account per day), sorted by slug within the account; the plan is sorted by (date, account). Platform times stagger tiktok +0 / reels +30 / shorts +60 from the account base time (wrapping midnight).
S2. **Findings:** `C1-horario` FAIL per ready video of an account without a valid base time; `C4-cuenta-registrada` AVISO per ready script of an unregistered account; `C3-dia-cuenta` FAIL honesty assert (never triggers by construction, kept from the legacy gate).
S3. **Exclusions/labels:** slugs present in `metricas/metricas.csv` (column 2, skipping comments/header) are excluded unless `--todos`; series labels come from `series/*.yml` `episodios[].guion_slug` as `EP<n> of <nombre>`; `kitReady` = non-empty `publish/` dir in the package; duration from `timeline.duracion_s`.
S4. **Accounts:** ids + base times from legacy `fabrica-guiones/cuentas.yml` (`publicacion_por_cuenta.horario`) in file order when present; otherwise from the canonical `AccountStore` (`publication.schedule`).
S5. **CLI/date:** `--desde YYYY-MM-DD`; invalid date prints the GATE line and exits 1 immediately (legacy behavior). Default start = next Monday strictly after today in UTC-3 (America/Argentina/Buenos_Aires). `--gate` exits 1 on any FAIL finding and prints the GATE line. Missing scripts directory yields an empty plan (no exit 5) because the corpus may legitimately be empty in a canonical workspace.
S6. **Shared manifest scan:** new `ManifestIndex` in `core:engine` (single tolerant `salidas/*/manifest.json` scanner); `PacingAnalyzer.wpmByAccount` refactored onto it with identical results (its tests unchanged).
S7. No regressions: full build matrix, parity and acceptance stay green.

## Tasks

| ID | Specs | Route | Status | Evidence |
|---|---|---|---|---|
| T1 | S1–S4, S6 | inline | done | `CalendarPlanner`, `ManifestIndex`, pacing refactor, planner/unit tests |
| T2 | S5 | inline | done | `calendar` command wired in `Main.kt` |
| T3 | S7 | inline | done | PR #88 squash `04677c5`; main CI 48852362925 success |

## Log

L1 (assistant): Second Phase 6 parity unit (DAILY stage). Legacy fill order is cuentas.yml file order (docstring says alphabetical; entries end sorted by date/account either way, so output is identical).
