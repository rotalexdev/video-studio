# Audio doctor + hardware probe (Phase 2)

Objective: Add `audio doctor` with the §12.2 hardware probe and device planner, so the audio subsystem can report the machine, catalog providers, and binary presence before any real provider runs.
Branch: `feat/audio-doctor`.
Delivery strategy: `ask-on-risk`.
Test runner: Gradle `test` (JUnit 5 + `kotlin.test`) via GitHub CI only; no toolchain is installed or run on the recovery machine.

## Specs

S1. "Delivery: ports, catalog, hardware, providers (mock, z-ai, audio.cpp CLI/server, OpenAI-compatible), cache, voice profiles, `audio doctor/models/tts/asr`, `qa audio`." This unit delivers hardware + `audio doctor`; real providers land in later Phase 2 units.
S2. `HardwareProbe`: OS/arch from system properties, CPU cores from `Runtime.availableProcessors()`, RAM from `OperatingSystemMXBean` total physical memory (0.0 when unavailable), and devices from `audiocpp_cli --list-devices --json` when that binary resolves (env override or PATH), parsed tolerantly (any failure → no devices, never a crash).
S3. `DevicePlanner`: pure deterministic choice over a `ModelSpec`. Insufficient RAM falls back to `cpu` with the reason recorded; otherwise the first GPU backend in the spec (expanding `best` to cuda → vulkan → metal → cpu) is chosen when a GPU device is present; otherwise `cpu`. `threads` is the profile core count (at least 1) and the reason always explains the decision (§12.2).
S4. Binary location: a configured binary path wins when it exists; otherwise PATH entries are searched for an executable file. Provider presence for `audio doctor` uses the catalog `binary`/`base_url`/`token_env` config: CLI providers are present when their binary resolves; HTTP providers report their configured endpoint and whether the token env var is set (never the secret itself).
S5. CLI: `audio doctor [--catalog <file>] [--json]` prints hardware (os/arch/cores/RAM/devices) and per-provider presence. Informational only: always exits `0` (missing binaries are reported, not fatal) except a malformed catalog file, which exits `5`.
S6. No build runs on the recovery machine (see Engram `policy/no-installs-this-machine`); verification is GitHub CI `gradlew build` on Ubuntu and Windows. Continuation is standing instruction: "Sigue, sin preguntarme las cosas que no sean tan problemáticas" and "Hazlo, seguí y no pares a menos que sea necesario" (2026-12-07).

## Tasks

| ID | Spec | Route | Status | Evidence |
|---|---|---|---|---|
| T1 | S2, S4 | inline | completed | `HardwareProbe` + `BinaryLocator` + tolerante audiocpp listing (commit `27cab78`) |
| T2 | S3 | inline | completed | `DevicePlanner` pure rules (commit `27cab78`) |
| T3 | S5 | inline | completed | `audio doctor` CLI + README (commit `27cab78`) |
| T4 | S1–S6 | inline | completed | RED run `47799236145`; GREEN run `47800044143` Ubuntu+Windows at `27cab78` |

## Log

L1 (user, verbatim, 2026-12-07): "Hazlo, seguí y no pares a menos que sea necesario" — execute Phase 2 continuation without stopping for non-problematic decisions.
L2 (assistant): Scoped from PLAN §12.2 (HardwareProbe via `audiocpp_cli --list-devices --json` + MXBean RAM/CPU; DevicePlanner respects `minRamGb`/`minVramGb` and explains `DevicePlan.reason`) and §8 (`HardwareProfile`, `DevicePlan` fields). Also captured the exact legacy z-ai invocation for the next unit from `scripts/colabfarm/calibrate.mjs`: `z-ai tts -i <text> -o <wav> -v <voice> -s <speed> -f wav`.
L3 (assistant): Tests-first commit observed RED in CI run `47799236145` (unresolved `DevicePlanner`/`HardwareProbe`/`BinaryLocator`). Implementation in `27cab78`; GREEN: CI run `47800044143`, `gradlew build` success on Ubuntu and Windows. Planner rules are pure and pinned by tests (GPU choice, `best` expansion, spec order, insufficient-RAM CPU fallback, no-GPU CPU); the probe tolerates missing/failing audiocpp binaries (empty device list, never a crash) and `audio doctor` reports provider presence from the catalog without ever executing a provider binary. No local build was run per `policy/no-installs-this-machine`.
