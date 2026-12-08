# Studio server skeleton + projects API (Phase 4)

Objective: First Phase 4 unit — the `:studio:server` Ktor module with `/api/health` and the projects API persisted as `projects/<id>.json`, plus the `serve` CLI command (localhost, blocking).
Branch: `feat/studio-server`.
Delivery strategy: `ask-on-risk`.
Test runner: Gradle `test` (JUnit 5 + `kotlin.test`, ktor test host) via GitHub CI only; no toolchain is installed or run on the recovery machine.

## Specs

S1. "`studio/server`: Ktor; serves static assets, API, SSE, auth, and tunnel." (§14.1) This unit ships health + projects; static assets, SSE jobs, auth, and tunnel land in later Phase 4 units.
S2. Routes (§14.5): `GET /api/health`, `GET /api/projects`, `GET /api/projects/{id}`, `PUT /api/projects/{id}` (save), `POST /api/projects` (create). Persistence: "`projects/<id>.json` on disk" (§14.2) under the workspace root.
S3. Ktor is not in the external catalog, so it goes to the local catalog (`gradle/libs.versions.toml`, §7.2 rule for missing libraries): ktor 3.6.2 (latest stable at implementation time), server-core + CIO + content-negotiation + serialization-json; test-host for tests.
S4. Default bind is localhost; `serve --port <n>` (default 8080) per §10.1 `serve [--port] [--public] [--tunnel quick|named] [--token]` — public/tunnel/token are later units (§14.6).
S5. No build runs on the recovery machine (see Engram `policy/no-installs-this-machine`); verification is GitHub CI `gradlew build` on Ubuntu and Windows. Standing instruction: continue Phase 4 until complete.

## Tasks

| ID | Spec | Route | Status | Evidence |
|---|---|---|---|---|
| T1 | S2, S5 | inline | completed | RED run `48056929469` (unresolved `ProjectStore`) |
| T2 | S2 | inline | completed | Domain `StudioProject`/`StudioProjectDraft` + `ProjectStore` (commit `8f19939`) |
| T3 | S1, S4 | inline | completed | Ktor routes + `serve` CLI + registration (commits `8f19939`…`256b869`) |
| T4 | S1–S5 | inline | completed | CI green Ubuntu+Windows + acceptance (`48064094287`) |

## Log

L1 (user, verbatim, 2026-12-08): "Bueno seguimos con fase 4" — continue with Phase 4.
L2 (assistant): Explored first: §14 splits naturally into server-first units (testable headless) before the Kotlin/JS shell. Project documents reuse domain `SceneCue` (the render cue shape) so a saved studio project is already render-compatible; ids are slugified names with numeric suffixes on collision, validated on every access (no path traversal through `../`).
L3 (assistant): Tests-first commit observed RED in CI run `48056929469` (unresolved `ProjectStore`). Implementation in `8f19939` plus bring-up fixes: Ktor 3.6.2 exposes `ContentNegotiation` as a route-scoped top-level property whose import the compiler rejects as a package import — the API now uses manual JSON (`receiveText`/`respondText` with kotlinx) instead of the negotiation plugin; the health body initially serialized to `{}` because kotlinx omits default-valued properties unless `encodeDefaults=true` (fixed). CI also gained a test-report dump step on failure and full exception formatting for the server module. GREEN: CI run `48064094287` — build Ubuntu+Windows and acceptance job all success, including the health + full CRUD roundtrip through the Ktor test host. No local build was run per `policy/no-installs-this-machine`.
