# TUI actions: execute the snapshot catalog headlessly (Phase 6 follow-up)

Objective: make the §11 actions declared by the TUI foundation snapshot executable through `video-studio tui --action <id> [--job <id>]`, reusing the same services/persistence as the CLI — no duplicated logic.
Branch: `feat/tui-actions`.
Test runner: Gradle + CI only (same rules as the foundation unit).

## Specs

S1. **Shared job records:** move `RemoteJobRecord`/`RemoteJobRecords` from `:cli` to `:remote` (`jvmMain`, package `com.rotalex.videostudio.remote`) so CLI, studio server and `:tui` share one persistence implementation. CLI command behavior is unchanged.
S2. **Executor (`:tui`):** `TuiActionExecutor` executes `pipeline-daily` (same `PipelinePlanner` dry-run plan as `pipeline daily`; real pipeline execution does not exist yet), `board` (one-line `BoardBuilder` summary), `open-job` (record + log tail via `RemoteJobRecords`), `cancel-job` (state `cancelled` + log line, mirroring `job cancel`; terminal jobs and missing ids fail), `open-studio` (reports the `studio serve` command; browser opening needs the serve lifecycle and stays a follow-up). Unknown actions and missing job ids fail with a message.
S3. **CLI wiring:** `tui --action <id> [--job <id>] [--json]` prints the result (plain or JSON) and exits 5 on failure (§10.3), 0 on success.
S4. **Snapshot reader:** `TuiJobReader` falls back to the studio-server `status` field when `state` is absent, so studio jobs show their real state.
S5. No regressions: full build matrix (Ubuntu/Windows), parity and acceptance stay green; the moved records keep their on-disk JSON shape.

## Tasks

| ID | Specs | Route | Status | Evidence |
|---|---|---|---|---|
| T1 | S1, S4 | inline | done | Records moved to `:remote`; CLI imports updated; reader status fallback + test |
| T2 | S2–S3 | inline | done | `TuiActionExecutor`, `tui --action/--job` wiring, executor tests |
| T3 | S5 | inline | done | PR #86 squash `2ec98bc`; main CI 48832401770 green (Ubuntu/Windows/parity/acceptance) |

## Log

L1 (assistant): Scope is action execution on top of the merged foundation (PR #83). Interactive Mosaic key handling remains a later unit; the executor is the shared headless core the interactive screen will call.
