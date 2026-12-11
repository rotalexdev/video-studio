# Parity: campaign (T42) — Phase 6 tool port

Objective: port legacy `scripts/campanas.py` (weekly campaigns over the calendar plan) to Kotlin behind `video-studio campaign [--legacy <payload>] [--desde <date>] [--gate] [--json]`, building the week plan in-process through `CalendarPlanner` instead of the legacy subprocess.
Branch: `feat/parity-campaign`.
Test runner: Gradle + CI only.

## Specs

S1. **Week anchoring:** `--desde` invalid → FAIL `C1-fecha` and fall back to next Monday (UTC-3); non-Monday → AVISO `C2-reanclada` anchored to that week's Monday; absent → next Monday. The plan is built for the anchored week with all published included (legacy `--todos`).
S2. **Campaigns:** accounts = bio offers (`bio_por_cuenta.oferta` from legacy `cuentas.yml`, else canonical accounts with empty offer) ∪ plan accounts, sorted. Per account: fixed CTA from the bio, weekly topic (series names joined, `(mixed)` when none), episodes with calendar schedules and series/EP resolution from the series files. Accounts without slots → AVISO `C4-cuenta-sin-slots`; slot slugs missing from `guiones/` → FAIL `C5-slot-roto`; fewer than 3 slots → AVISO `C6-campana-corta`. The week file `fabrica-guiones/campanas/<monday>.md` is always written with the daily checklist.
S3. **Gate:** exit 1 on FAIL findings (C1/C5) with `--gate`.
S4. No regressions: full build matrix, parity and acceptance stay green.

## Tasks

| ID | Specs | Route | Status | Evidence |
|---|---|---|---|---|
| T1 | S1–S2 | inline | done | `CampaignPlanner` + domain models + unit tests (week assembly, C4/C5/C6, anchoring, rendering, bio parsing) |
| T2 | S3 | inline | done | `campaign` command wired in `Main.kt` + manual inventory entry |
| T3 | S4 | inline | pending | CI green on PR; merge on green; main CI verified |

## Log

L1 (assistant): Twelfth Phase 6 parity unit (WEEKLY stage). Also closes `parity-playbook.md` T3 (PR #95; main CI 48889373165 success).
