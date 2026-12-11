# Parity: identity (T17) — Phase 6 tool port

Objective: port legacy `scripts/identidad.py` (canonical per-account identity sheets plus the C1–C5 consistency check) to Kotlin behind `video-studio identity [--legacy <payload>] [--hojas] [--check] [--gate] [--json]`, with check rules and sheet sections matching the legacy tool.
Branch: `feat/parity-identity`.
Test runner: Gradle + CI only.

## Specs

S1. **Check:** `C5-banda-unica` AVISO per band style shared by 2+ accounts; `C4-color-pack` AVISO per account without `download/color-pack/<cuenta>/tokens.json`; `C1-cuenta-registrada` FAIL per script/package whose account is not registered; `C2-voz-cuenta` FAIL when `manifest.voz.vozId` differs from the account voice; `C3-poster-existe` FAIL per manifest poster missing on disk. Findings keep the legacy evaluation order (C5, C4, C1 scripts, packages).
S2. **Sheets:** `--hojas` writes `fabrica-guiones/identidad/<cuenta>.md` per account with seed/variant/personality, light palette roles present in the color-pack, voice row from `voces.yml` (shared `VoiceProfileLoader`), recipe retiming/stacking/band, bible tone/treatment/limits, publication block and live script/package lists. Missing pieces degrade to the legacy empty-section lines.
S3. **Inputs:** accounts from legacy `cuentas.yml` (recipe/band/publication, file order) when present, otherwise from the canonical `AccountStore`; packages via the shared `ManifestIndex` (extended with `voz.vozId` and poster files); bible from the legacy bible file or the store bible. Default action (no flag) runs the check.
S4. No regressions: full build matrix, parity and acceptance stay green.

## Tasks

| ID | Specs | Route | Status | Evidence |
|---|---|---|---|---|
| T1 | S1–S3 | inline | done | `IdentityChecker` + domain models + unit tests (C1–C5 order, sheet rendering, legacy cuentas/bible/palette parsing, package poster resolution) |
| T2 | S2–S3 | inline | done | `identity` command wired in `Main.kt` |
| T3 | S4 | inline | done | PR #94 squash `dac5426`; main CI 48887007797 success |

## Log

L1 (assistant): Eighth Phase 6 parity unit. Also closes `parity-snapshot.md` T3 (PR #92; main CI 48882057781 success).
