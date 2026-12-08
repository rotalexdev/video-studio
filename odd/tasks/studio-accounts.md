# Studio accounts API (Phase 4)

Objective: Phase 4 accounts slice — expose the existing `AccountStore` over the studio Ktor API (§14.5): list/create/get/update/delete, validate, zip import/export, all token-guarded, with zero accounts as a valid empty state.
Branch: `feat/studio-accounts`.
Test runner: Gradle + CI only; no toolchain is installed or run on the recovery machine.

## Specs

S1. `GET /api/accounts` returns a JSON array of accounts from the workspace store; with zero accounts the body is exactly `[]` (the product ships no accounts and never invents data).

S2. `POST /api/accounts` accepts an `AccountBundle` JSON body and answers `201` with the created bundle. An existing id answers `409`; a bundle the store rejects answers `400` with the store's message.

S3. `GET /api/accounts/{id}` answers `200` with the `AccountBundle` (account, bible, series) or `404` when missing.

S4. `PUT /api/accounts/{id}` updates and answers `200` with the stored bundle; `400` when the body's `account.id` differs from the path or the store rejects it; `404` when missing.

S5. `DELETE /api/accounts/{id}` answers `204`; `404` when missing.

S6. `POST /api/accounts/{id}/validate` answers `200` with the `AccountValidation` of the stored bundle (`valid`, `errors`, `warnings`); `404` when missing.

S7. `POST /api/accounts/import` accepts a raw zip `application/zip`/octet-stream body and answers `201` with the imported bundle; `?force=true` overwrites an existing id; invalid or conflicting bundles answer `400`.

S8. `GET /api/accounts/{id}/export` answers `200` with the zip bytes (`application/zip`, `Content-Disposition: attachment; filename="<id>.zip"`); `404` when missing. Export → import round-trips on the same workspace.

S9. Every accounts route enforces the session token exactly like projects: `401` without/with a wrong `X-Studio-Token` when a token is configured; `/api/health` stays public.

S10. `StudioServer.start()` wires `FileAccountStore(workspaceRoot)` automatically; `serve`/`studio serve` keep their surface. `:studio:server` gains a `:core:accounts` dependency.

S11. No regressions: health, projects, jobs, assets/i18n, engine loading, and the acceptance job stay green.

## Tasks

| ID | Specs | Route | Status | Evidence |
|---|---|---|---|---|
| T1 | S1–S9 | inline | pending | RED: `StudioAccountsTest` fails with 404 (routes absent) |
| T2 | S1–S10 | inline | pending | `StudioAccounts.kt` routes, shared token guard, `FileAccountStore` wiring, dependency |
| T3 | S1–S11 | inline | pending | CI green Ubuntu+Windows+acceptance; docs; PR; merge on green |

## Log

L1 (assistant): The legacy studio baked account presets into the build; this unit instead exposes the canonical `AccountStore` so the Phase 4 web UI can manage accounts as data, per PLAN §14.5. Import/export reuse the same zip bundle format as the CLI, so `account export` output imports through the API and vice versa.

L2 (assistant): Status mapping follows the existing studio style: `400` for rejected payloads, `404` for unknown ids, `409` for create conflicts. Import failures collapse to `400` (including duplicate ids without `force`), matching the store's `IllegalArgumentException` contract.
