# Studio render target routing: local vs Colab via the remote runners (Phase 5)

Objective: let `POST /api/render` choose where a render runs — `target: "local"` (today's behavior) or `target: "colab"` (through `ColabJobRunner` with the process transport) — with the choice persisted on the job record and reflected in its events.
Branch: `feat/studio-target-routing`.
Test runner: Gradle + CI only; routing tests use scripted fakes (no real Colab, no render binaries).

## Specs

S1. **Request/spec:** `RenderRequest` gains `target: String?` (`null`/`local`/`colab`; anything else is a `400`). `RenderSpec` gains `target: String = "local"` (resolved and validated by `RenderRequests.resolve`, slug/path rules unchanged).

S2. **Persistence:** `StudioJob` gains additive defaulted `target: String = "local"` so queued Colab jobs re-enqueue against the correct runner after a restart.

S3. **Routing:** `JobService` accepts an optional `remoteRunner: RenderRunner?` (the Colab-backed runner). A `colab` spec runs through it; without one configured it fails the job with an explicit `target colab is not configured` error instead of silently running locally. Local specs keep today's path untouched.

S4. **Server wiring:** `registerStudioRoutes` gains an optional `colabRunner: RenderRunner? = null`; `StudioServer` builds the production one (ColabJobRunner over `ProcessColabCli`, session `video-studio`, keep=false) only when constructed with `colabEnabled = true`, and `serve` gains `--colab` to opt in (default off: no behavior change).

S5. No regressions: existing job tests (local completion, SSE, artifacts, token, shutdown — including persisted jobs without the new field), parity and acceptance stay green.

## Tasks

| ID | Specs | Route | Status | Evidence |
|---|---|---|---|---|
| T1 | S1–S3 | inline | completed | RED run `48776699193`: unresolved target plumbing |
| T2 | S1–S4 | inline | completed | Target fields + routing + ColabRenderRunner + `--colab` (commit `044987d`) |
| T3 | S5 | inline | completed | CI green `48778307519` (Ubuntu+Windows+parity+acceptance); PR; merge on green |

## Log

L1 (assistant): §15.3 keeps the API identical across targets (“the server uses the same API; the tunnel is only transport”), so routing lives behind `POST /api/render`'s existing surface with one additive field. Default stays local; Colab is opt-in per request and per server.

L2 (assistant): GREEN `48778307519` first try. `ProcessColabCli` moved from `:cli` to `:remote` jvmMain (the server cannot depend on the CLI). Colab remains opt-in on both axes: per-request `target` and server-side `--colab`; a colab request against a server without the runner fails the job explicitly instead of silently rendering locally.
