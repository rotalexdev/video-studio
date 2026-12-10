# Autosave controller in shared: debounced server saves (Phase 4/6 pulled forward)

Objective: automatic persistence for editor state — after edits settle, dirty projects save themselves to the studio server through the shared API client, replacing the manual Save button flow as the primary path (manual save remains as an explicit flush).
Branch: `feat/autosave`.
Test runner: Gradle + CI only; controller tests use a fake saver and virtual time (no network, no wall-clock sleeps beyond tiny polls).

## Specs

S1. **`AutosaveController` (commonMain):** constructed with a `save: suspend (StudioProject) -> StudioProject` lambda, a debounce window (default 800ms on the injected scope's dispatcher), and an `onError` callback. `attach(scope)` starts observing; `submit(state, revision)` schedules a save when the state is dirty; saves are serialized (one in flight) and coalesced: a revision arriving mid-save triggers exactly one follow-up save with the latest project.

S2. **Revision guard:** every `submit` carries a monotonically increasing revision from the caller; completions for an older revision never overwrite newer saved state. `flushNow(state, revision)` saves immediately (manual Save button) through the same serialization.

S3. **`StudioState` revision tracking:** `load` resets the revision to 0 and clears `savedRevision`; every state-changing transition (`editProject` success path, undo/redo) increments `revision`. `markSaved(revision)` returns a copy with `dirty = false` and `savedRevision = revision` only when the saved revision is still the current one; a stale completion keeps `dirty = true`.

S4. **Shell wiring:** desktop, Android and web construct the controller with `apiClient.saveProject`, submit on every state change after `load`, and keep their Save buttons calling `flushNow`. Errors surface through the existing error text channel; a failed save leaves the project dirty.

S5. No regressions: shared/desktop/android/webApp tests, timeline ops, parity boot/API checks and acceptance stay green.

## Tasks

| ID | Specs | Route | Status | Evidence |
|---|---|---|---|---|
| T1 | S1–S3 | inline | completed | RED run `48510616996`: unresolved controller/revision APIs (+ Maven 429 flake) |
| T2 | S1–S3 | inline | completed | `AutosaveController` + revision tracking (commits `87a54ec`, `7d23faa`, `b2881d8`) |
| T3 | S4–S5 | inline | completed | Shells wired; CI green `48512545611` (rerun for Windows webpack flake); PR; merge on green |

## Log

L1 (assistant): The legacy autosave persisted to IndexedDB per slug with debounce and a sha guard (qa_studio.py section 10). The shared equivalent persists to the studio server (the project store is already the source of truth for every client), keeping the same contract: edits settle → save; reload restores the saved state; a stale completion cannot clobber newer edits.

L2 (assistant): GREEN `48512545611` after rerun (Windows wasm webpack flake; Ubuntu/parity/acceptance were green on first attempt). Semantics: burst edits coalesce to one save after the debounce window, in-flight submissions coalesce to one follow-up with the newest project, clean states never save, failures report via onError and retry stays pending; revision guard prevents stale completions from clearing dirty.
