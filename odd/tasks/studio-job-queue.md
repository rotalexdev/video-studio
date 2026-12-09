# Studio job queue: bounded FIFO worker pool (Phase 4, Option A)

Objective: bound render parallelism in `JobService` — today every submit launches immediately on `Dispatchers.Default` with no limit, so simultaneous renders contend for CPU/disk. Replace with a FIFO channel and a configurable number of workers (default 1), persisting the render spec in `job.json` so queued jobs survive restarts.
Branch: `feat/studio-job-queue`.
Test runner: Gradle + CI only; a latch-blocking fake runner proves concurrency limits without real renders.

## Specs

S1. `JobService(..., concurrency = 1)`: `require(concurrency >= 1)`. Submit persists the full spec in `job.json` (new additive `StudioJob` fields: `script`, `narration`, `draft`, `themeAccount`, `chunkSize`, `density` — all defaulted, so old files still decode) and enqueues; `concurrency` workers consume FIFO and run the existing render flow. `done`/`failed` transitions and SSE behavior are unchanged.

S2. **Restart recovery** in `JobService` init: persisted `queued` jobs are re-enqueued in directory order; persisted `running` jobs are marked `failed` with an interrupted-by-restart error. A queued job whose persisted spec is missing (pre-queue format) fails with that reason instead of running.

S3. **Configuration**: `serve`/`studio serve` gain `--concurrency <n>` (default 1, must be ≥ 1) threaded through `StudioServer` into `JobService`. The startup line reports it.

S4. No API shape breakage beyond the additive persisted fields: status/artifacts/error JSON consumers keep working; existing job tests (completion, SSE, artifacts, token, shutdown) stay green.

## Tasks

| ID | Specs | Route | Status | Evidence |
|---|---|---|---|---|
| T1 | S1–S2 | inline | completed | RED runs `48372104631`/`48373385541`: absent queue fields/workers (compile) |
| T2 | S1–S3 | inline | completed | FIFO workers, spec persistence, recovery, `--concurrency` (commits `bd53468`, `237599f`) |
| T3 | S1–S4 | inline | completed | CI green `48375126257` (Ubuntu+Windows+acceptance); README; PR; merge on green |

## Log

L1 (assistant): Implements the Option A decision recorded in PLAN §18 (bounded in-process FIFO pool; default 1 because one render already saturates CPU via ffmpeg/fast-compose; external brokers rejected). Persisting the spec is required for honest restart recovery — `StudioJob` today stores no inputs, so queued jobs could not be re-run after a restart without it.

L2 (assistant): GREEN `48375126257`. The latch-based test proves the bound (max 2 concurrent with concurrency=2, third stays queued, FIFO start order) and recovery (queued re-runs to done, running marked failed with interrupted-by-restart error). Spec persistence is additive with defaults, so pre-queue job files still decode and fail explicitly if ever re-queued.
