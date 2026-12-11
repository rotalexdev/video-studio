# TUI foundation: snapshot service + Mosaic shell with Mordant fallback (Phase 6 pulled forward)

Objective: land the isolated `:tui` module from PLAN §11 — a read-model snapshot of workspace state (pipeline/board/status/jobs/accounts/hardware) rendered by a Mosaic main screen, with an identical Mordant plain-text fallback behind `--no-tui`. No duplicated business logic: the snapshot consumes the same engine services and account store as the CLI.
Branch: `feat/tui-foundation`.
Test runner: Gradle + CI only; rendering is verified by snapshot content assertions (Mosaic needs a TTY to open; the Mordant path is the in-terminal fallback) — no interactive terminal in CI.

## Specs

S1. **Snapshot service (`:tui`):** `TuiSnapshotService(workspaceRoot, accountStore, jobRecords)` produces an immutable `TuiSnapshot` with: accounts (id/label/status, or the zero-account empty state), board findings + matrix counts, tanda status (up-to-date/pending counts), persisted jobs (id/state/target/session), audio hardware summary (os/arch/cores/ram/devices) and gate alerts (board findings classified as blockers). Service failures degrade to recorded error lines instead of throwing. Inputs are injected providers so tests run entirely on fakes/temp dirs.

S2. **Actions (declared, not executed):** the snapshot carries the action catalog from §11 (`pipeline daily`, `board`, open job, cancel job, open studio) as data with enablement (e.g. cancel disabled without a selected job). Execution wiring through the CLI commands is a follow-up unit.

S3. **Mosaic shell:** `runMosaicMain` renders the snapshot sections (pipeline/board, jobs, audio, gates, accounts, actions help). The composable rendering function is pure over a snapshot value (testable content function returning the lines is shared with the fallback).

S4. **Mordant fallback:** `renderTuiPlain(snapshot): String` produces the same sections as plain text (used for `--no-tui`, non-TTY output, and tests).

S5. **CLI wiring:** root `tui` command with `--no-tui` flag and `--json` (snapshot JSON). Default path runs Mosaic; `--no-tui` prints the Mordant/plain rendering. Exit codes follow §10.3 (0 success; 5 config errors such as a missing workspace).

S6. No regressions: CLI commands, remote records, build matrix, parity and acceptance stay green.

## Tasks

| ID | Specs | Route | Status | Evidence |
|---|---|---|---|---|
| T1 | S1–S4 | inline | done | Snapshot/render/job-reader tests in `TuiSnapshotTest` (CI-run) |
| T2 | S1–S4 | inline | done | `:tui` module: `TuiSnapshotService`, shared `tuiLines`, Mordant `printTuiPlain`, Mosaic `TuiScreen`/`runTuiMosaic` |
| T3 | S5–S6 | inline | done | `tui` command wired (`--no-tui`, `--json`, `--legacy`, exit 5); PR #83 squash `160c3d6`, main CI 48808416591 green |

## Log

L1 (assistant): Scope is the foundation slice of §11 (isolated module, shared snapshot, both renderers, command). Interactive actions (starting the pipeline, opening jobs in a browser) wire up in follow-up units on top of the same snapshot.
L2 (assistant, 2026-12-11): Implemented `:tui` (Mosaic 0.18.0 `com.jakewharton.mosaic:mosaic-runtime`, Mordant 3.1.1), `TuiSnapshotService` over `AccountStore`/`BoardBuilder`/`TandaStatusChecker`/`HardwareProbe` with injected providers and error-line degradation, tolerant `TuiJobReader` over `jobs/<id>/job.json` (the CLI record type stays in `:cli`, so no cycle), shared line rendering for both surfaces, and `video-studio tui [--no-tui] [--json] [--legacy <payload>]`. Non-interactive terminals fall back to plain rendering. Action execution + account screens remain follow-ups.
L3 (assistant, 2026-12-11): Merged PR #83 (`160c3d6`); main CI 48808416591 green on Ubuntu + Windows + parity + acceptance. Follow-up: first Release dry-run found `gradlew` stored non-executable (100644) in Git — CI compensates with `chmod +x`, `release.yml` did not (exit 126). Fixed by setting the executable bit in the index (`fix/gradlew-executable`).
