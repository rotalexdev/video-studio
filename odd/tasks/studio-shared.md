# Shared KMP module: StudioState + Studio API client (CMP extraction, step 1)

Objective: extract the client-agnostic studio logic all future clients (desktopApp, androidApp, webApp) will share — editor state with undo/redo and a typed client for the existing Ktor API — into a Kotlin Multiplatform `:shared` module (JVM + wasmJs compile proof). Backend (`studio:server`) unchanged.
Branch: `feat/shared-module`.
Test runner: Gradle + CI only; API client tests use Ktor MockEngine, never the network.

## Specs

S1. `core:domain` becomes multiplatform (jvm + wasmJs): all sources are common Kotlin except `ports/AccountStore.kt` (uses `java.nio.file.Path`), which moves to `jvmMain`. JVM consumers keep working unchanged; the wasmJs variant compiles with no JVM-only references in common code.

S2. `:shared` module (KMP, `jvm()` + `wasmJs()`) with commonMain depending on `:core:domain`, Ktor client core, coroutines and kotlinx-serialization JSON. No `java.*` imports in commonMain.

S3. `StudioState` (common): project, `selectedBeatId`, `playheadFrame`, `zoom`, `dirty`, `jobId`, undo/redo stacks of project snapshots. Operations: `load` (resets selection/playhead/dirty/history), `selectCue` (unknown beat = no-op), `setPlayhead` (clamped ≥ 0), `zoomIn`/`zoomOut` (clamped 0.25–4.0), `editProject` (pushes undo snapshot, sets dirty, clears redo; equal result = no-op), `editCueText` (by beatId), `undo`/`redo` (empty stack = no-op; new edit clears redo), `markSaved`, `withJob`.

S4. `StudioApiClient` (common): constructed with `baseUrl`, a token provider, and an injected `HttpClient`. Adds `X-Studio-Token` when the provider is non-null. Methods: `health()` (boolean), `listProjects()`, `getProject(id)` (404 → null), `createProject(draft)`, `saveProject(project)`, `deleteProject(id)` (204 → true, 404 → false), `listAccounts()`. Non-success responses throw `StudioApiException(status, body)` except the documented null/false cases. A JVM factory builds the CIO-backed client for desktop/JVM hosts.

S5. Common tests (run on JVM in CI) pin S3 semantics and S4 behavior against MockEngine: token header sent, draft serialized on create, 404 mapping, error exception carrying status/body.

S6. No regressions: all existing modules, the wasmJs compile of `:spike:cmp-render`, web distribution guard, and the acceptance job stay green.

## Tasks

| ID | Specs | Route | Status | Evidence |
|---|---|---|---|---|
| T1 | S2–S5 | inline | pending | RED: shared tests against absent `StudioState`/`StudioApiClient` |
| T2 | S1–S4 | inline | pending | Domain KMP conversion, `:shared` implementation |
| T3 | S1–S6 | inline | pending | CI green Ubuntu+Windows+acceptance; docs; PR; merge on green |

## Log

L1 (user): "Si" — approving the proposed next step after the generated-chunk proof: extract the shared module (state + API client) as the base for desktopApp/androidApp/webApp.

L2 (assistant): Feasibility checked first: `core:domain` has exactly one JVM-only file (`ports/AccountStore.kt`, `java.nio.file.Path`) and no tests of its own, so KMP conversion is a build-file change plus one file move to `jvmMain`. Ktor client engine stays platform-side: common code takes an injected `HttpClient`; the JVM factory wires CIO.
