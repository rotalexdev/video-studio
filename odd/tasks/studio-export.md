# Studio export API: publish-kit package download (§14.5) (Phase 4)

Objective: `POST /api/export` builds the publish package for a workspace script through the existing `PublishKitBuilder` (same motor as the `publish kit` CLI) and returns it as a verified zip download — per-platform captions, `publish-kit.json`, and poster covers when a rendered package for the script exists in the workspace `salidas/`.
Branch: `feat/studio-export`.
Test runner: Gradle + CI only; no render binaries are needed (the builder is text-only).

## Specs

S1. `POST /api/export {slug?, script, narration?, account?}` answers `200` `application/zip` with `Content-Disposition: attachment; filename="<slug>-publish-kit.zip"`. Entries: `caption-tiktok.txt`, `caption-reels.txt`, `caption-shorts.txt`, `publish-kit.json`, plus `posters/<name>.png` for every cover in the matched rendered package (found by script sha256 via `PublishKitBuilder.findPackageBySha`), when one exists.

S2. Slug defaults to `BibleLintService.slugOf(script file name)` (the CLI rule). Script and narration paths follow render rules: workspace-relative or absolute-inside-workspace, must exist, traversal rejected with `400`.

S3. Duration comes from the narration WAV analysis when narration is given and readable, else the script duration, else the last beat end; an unreadable narration falls back instead of failing the export. Publication (hashtags/schedule/tone) resolves from the account store for `account` or the script's own account; without a store/account the builder defaults apply.

S4. Malformed JSON, a missing/escaping script, a script the legacy reader rejects, and builder rejections (e.g. caption over limit) answer `400` with the underlying message. No partial zip is returned on failure.

S5. Token guard identical to the other groups (`401` without/with wrong token when configured; health stays public). Routes register when a workspace root is wired; `StudioServer.start()` always wires it.

S6. No regressions: health, projects, jobs, accounts, theme, audio, assets/i18n, engines, webApp/desktop/android modules, and acceptance stay green.

## Tasks

| ID | Specs | Route | Status | Evidence |
|---|---|---|---|---|
| T1 | S1–S5 | inline | completed | RED run `48340700218`: route absent (404) |
| T2 | S1–S5 | inline | completed | `StudioExport.kt` route + exporter, shared workspace path helper (commits `1def780`, `a3756e5`, `8866b3d`) |
| T3 | S1–S6 | inline | completed | CI green `48343290232` (Ubuntu+Windows+acceptance); README; PR; merge on green |

## Log

L1 (assistant): Design reuses the CLI publish-kit flow end to end (`LegacyScriptReader`, `PublishKitBuilder`, `findPackageBySha`, account publication) so the web export and `publish kit` CLI produce identical kits; the endpoint only adds workspace confinement, zip packaging and HTTP semantics.

L2 (assistant): Deliberately synchronous: the builder is text-only and fast (no render binaries), unlike MP4 rendering which stays in background jobs.

L3 (assistant): GREEN `48343290232`. Iteration notes: the error helper needed an `ApplicationCall` receiver (same pattern as accounts/audio); the shared workspace-path resolver was extracted from `RenderRequests` so export and render confine paths identically.
