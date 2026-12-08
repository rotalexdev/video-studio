# Studio theme API (§14.5) (Phase 4)

Objective: expose the bundled per-account M3 token packs over the studio API so the web shell can theme itself per account (`GET /api/theme/{account}`), plus a bundled-account list for pickers. Token-guarded like every other API group.
Branch: `feat/studio-theme`.
Test runner: Gradle + CI only; no toolchain is installed or run on the recovery machine.

## Specs

S1. `GET /api/theme/{account}` answers `200` with the `ThemeTokens` JSON (`meta` with account/seed/variant, `light` and `dark` role maps) for every bundled account (`estoico_diario`, `mentalidad_feroz`, `riqueza_mental`).

S2. An unknown account answers `404` with the loader's message naming the available bundled accounts.

S3. `GET /api/theme` answers `200` with `{"accounts":[...]}` listing the bundled theme accounts in canonical order, so the shell can offer them without duplicating the list.

S4. Both routes require the session token exactly like projects/accounts: `401` without/with a wrong `X-Studio-Token` when a token is configured; `/api/health` stays public.

S5. No regressions: health, projects, jobs, accounts, assets/i18n, engines, and the acceptance job stay green.

## Tasks

| ID | Specs | Route | Status | Evidence |
|---|---|---|---|---|
| T1 | S1–S4 | inline | completed | RED run `48146182007`: both suites 404 against absent routes |
| T2 | S1–S4 | inline | completed | `StudioTheme.kt` routes wired in `registerStudioRoutes` (commit `58729d5`) |
| T3 | S1–S5 | inline | completed | CI green `48146678468` (Ubuntu+Windows+acceptance); README |

## Log

L1 (assistant): The token packs already ship as byte-identical resources in `core/engine` and load through `ThemeTokensLoader.loadBundled`; the API is a thin token-guarded projection of that loader, so the web theme and the render theme can never drift.

L2 (assistant): Unknown accounts map to `404` rather than `400`: the account segment is a resource identifier, and the loader already enumerates the valid set in its message.

L3 (assistant): GREEN `48146678468`; `GET /api/theme/estoico_diario` returns the bundled pack (`meta.account`, light `#51625d`, dark `#b8cac5`) and unknown accounts answer `404` naming the bundled set. No local build was run per `policy/no-installs-this-machine`.
