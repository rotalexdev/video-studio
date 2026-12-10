# Remote foundation: ExecutionTarget, JobSpec/JobEvent, bundle + ColabJobRunner against a stub (Phase 5)

Objective: the Phase 5 core — a `:remote` module with the §15 model (`ExecutionTarget`, `JobRunner`, `JobSpec`, `JobEvent`), a deterministic job bundle builder, and `ColabJobRunner` driving an injected `ColabCli` transport through the full state machine. No real Colab in CI (§15.5: stub-driven tests).
Branch: `feat/remote-foundation`.
Test runner: Gradle + CI only; the colab CLI is faked in tests (recorded commands + scripted heartbeat/log files).

## Specs

S1. **Model (commonMain):** `ExecutionTarget` sealed (`Local`, `Colab(config)` with name/gpu/tpu/highMem/keep), `JobId` value, `JobSpec(id, target, command, inputs, outputs, env, timeoutSeconds, heartbeatIntervalMs, artifactBundle?)`, `JobEvent` sealed (`Queued`, `Uploading(progress)`, `Running`, `Heartbeat(atMs)`, `Stale`, `Downloading(progress)`, `Done`, `Failed(error)`, `Cancelled`), and `JobRunner { submit, monitor(id): Flow<JobEvent>, download(id, dest), cancel(id) }`.

S2. **Bundle builder:** `buildBundle(spec, inputsRoot, outZip)` writes a deterministic zip (entries sorted, timestamps zeroed): `job.json` (spec serialized), `run.sh` (runs the spec command), `bootstrap.sh` (unzip + exec run.sh), the input files (workspace-relative paths preserved), and returns the bundle sha256. Identical inputs produce identical bytes.

S3. **ColabJobRunner** over an injected `ColabCli` (`newSession`, `upload`, `exec`, `download`, `stop`, plus remote file reads for heartbeat/log): state machine `queued → uploading → running → downloading → done|failed|cancelled`; monitor polls heartbeat every `heartbeatIntervalMs`, emits `Stale` after 2 missed intervals, reconnects on transient read failures; success downloads `out.zip`, verifies sha256 against the bundle record, extracts into `jobs/<id>/`; failure downloads `diagnostics.zip` when available; `stop` unless `keep`. Bounded retries (2) on transient transport errors; permanent errors fail immediately.

S4. **LocalJobRunner:** same `JobRunner` contract executing the command as a local process in a job directory (process runner injected for tests), emitting running→done/failed and honoring cancel.

S5. Tests with fakes pin: state sequences, heartbeat/stale behavior, bundle determinism + contents, local runner success/failure/cancel. A real Colab session remains a manual (non-CI) check per §15.5.

## Tasks

| ID | Specs | Route | Status | Evidence |
|---|---|---|---|---|
| T1 | S1–S4 | inline | completed | RED runs `48622017585`/`48624883229`: unresolved model/runner types |
| T2 | S1–S4 | inline | completed | `:remote` module: model, deterministic bundle, Colab/Local runners (commits `de25780`..`28943b8`) |
| T3 | S5 | inline | completed | CI green `48635757233` (Ubuntu+Windows+parity+acceptance); PR; merge on green |

## Log

L1 (assistant): §15.2 step order is create session → bundle → upload → exec → monitor heartbeat/log → download out.zip (sha-verified) → stop unless keep. §15.4 idempotency (job.id + bundle.sha256) and bounded retries are encoded in the runner; `LocalJobRunner` shares the contract so the studio can route by target later.

L2 (assistant): GREEN `48635757233`. The transport is an injected `ColabCli` (production process launcher is the next unit's wiring; tests use a scripted fake). Bundle inputs are workspace-confined and the zip is deterministic (sorted entries, zero timestamps), giving the idempotency sha256. The JS yarn-lock store task is now disabled alongside the Wasm one (same Windows validation race).
