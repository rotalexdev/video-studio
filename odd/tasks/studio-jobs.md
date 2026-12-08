# Studio jobs: render API, SSE progress, artifacts (Phase 4)

Objective: Phase 4 render-job slice — `POST /api/render` enqueues a Phase 3 render, `GET /api/jobs/{id}` reports state, `GET /api/jobs/{id}/events` streams progress (SSE), and `GET /api/jobs/{id}/artifacts/{name}` downloads outputs, persisted under `jobs/<id>/`.
Branch: `feat/studio-jobs`.
Test runner: Gradle `test` (JUnit 5 + ktor test host) via GitHub CI only; no toolchain is installed or run on the recovery machine.

## Specs

S1. "`POST /api/render` Enqueue render; `GET /api/jobs/{id}` Status; `GET /api/jobs/{id}/events` Progress SSE; `GET /api/jobs/{id}/artifacts/{name}` Download" (§14.5). All job routes require the session token like the projects routes; `POST /api/render` answers `202` with the created job, unknown jobs are JSON 404, invalid ids/requests are JSON 400.

S2. Jobs persist under `jobs/<id>/job.json` (the `jobs/<id>/` layout from §14.6) with state `queued → running → done | failed`, `progress` (0..1), `message`, `artifacts`, and `error`. Job ids are server-generated and validated on every access, so a client id can never escape the jobs directory.

S3. Render request body: `{"slug":"...","script":"...","narration":"...","draft":false,"themeAccount":null,"chunkSize":null,"density":null}`. `script` and `narration` resolve relative to the workspace root; absolute paths and `..` escapes outside the workspace are rejected with 400, missing files are rejected with 400, and slugs are validated.

S4. SSE: `GET /api/jobs/{id}/events` streams the current job state as `event: job` + `data: <json>` whenever it changes and closes after `done`/`failed`. A missing job answers JSON 404 before the stream starts.

S5. "`GET /api/jobs/{id}/artifacts/{name}` Download" serves files from `jobs/<id>/package/` with traversal protection. Successful jobs record their artifact names; a runner failure marks the job `failed` with the error message and still leaves any produced files downloadable.

S6. `LocalRenderRunner` adapts the Phase 3 pipeline (`LegacyScriptReader` + `RenderVideoService`) using draft/final density and size defaults; the render package lands in `jobs/<id>/package/`. Unit tests inject a fake runner; the real render path stays covered by the acceptance job.

S7. No regressions: health, projects CRUD, auth, static/i18n routes, and the acceptance job stay green on Ubuntu, Windows, and the acceptance job.

## Tasks

| ID | Specs | Route | Status | Evidence |
|---|---|---|---|---|
| T1 | S1–S5 | inline | completed | RED run `48123482669` (unresolved `RenderSpec`, `JobService`, missing `jobs`/`workspaceRoot` params) |
| T2 | S2–S4 | inline | completed | `StudioJob`, `JobService`, `RenderSpec`/`RenderRunner`/`RenderRequests`, routes, SSE (commit `28bc978`) |
| T3 | S5, S6 | inline | completed | Artifact serving + `LocalRenderRunner`; `serve` now passes the workspace root (commit `28bc978`) |
| T4 | S1–S7 | inline | completed | CI green `48125047091` (Ubuntu+Windows+acceptance); README; PR |

## Log

L1 (assistant): Jobs next because the shell already lists projects and every later studio feature (render, export, download) needs the job contract. Kept the runner injectable so HTTP/state/SSE behavior is unit-tested without fast-compose, and the real Phase 3 pipeline plugs in behind `LocalRenderRunner`.

L2 (assistant): Request paths are workspace-confined (absolute or relative, normalized, must stay under the workspace root and exist); this keeps the local internet-exposed `--public` mode from turning the render route into an arbitrary file reader.

L3 (assistant): First GREEN attempt (`48124516370`) showed the behavior working but the test assertions expected pretty-printed JSON while `respondText` emits compact JSON; fixed the assertions in `6ecaee4`, then CI `48125047091` went fully green. Lesson: assert on compact JSON (`"status":"done"`) for HTTP bodies, `prettyPrint` is for persisted files only.

L4 (assistant): The `feat/studio-build` docs commit `90b95f5` had never been pushed, so PR #44 merged without the README/odd evidence updates. Recovered it onto this branch with `git cherry-pick 90b95f5`; both documents now land with this PR.
