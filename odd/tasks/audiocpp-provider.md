# Audio.cpp CLI provider (Phase 2)

Objective: Add `AudioCppCliProvider` implementing `TtsPort`/`AsrPort` over the upstream `audiocpp_cli` contract, verified against a stub binary, and fix the device-list parser to the real upstream JSON schema.
Branch: `feat/audiocpp-provider`.
Delivery strategy: `ask-on-risk`.
Test runner: Gradle `test` (JUnit 5 + `kotlin.test`) via GitHub CI only; no toolchain is installed or run on the recovery machine.

## Specs

S1. "`AudioCppCliProvider` | `audiocpp-cli` | Local TTS/ASR/clone/VC; `--task`, `--family`, `--model`, `--backend`, `--device`, `--seed`, `--threads`." Upstream CLI contract (audio.cpp `docs/usage.md`, fetched 2026-12-07): `audiocpp_cli --task tts|asr --family <family> --model <path> --backend cpu|cuda|vulkan|metal|best [--device <n>] [--threads <n>] --seed <n>`; TTS inputs `--text`, `--voice-id` (built-in voice) or `--voice-ref`, output `--out <wav>`; ASR input `--audio <wav>`, transcript via `--text-out <txt>` (also printed to stdout).
S2. Provider configuration is per model instance: family and model path are required constructor inputs; backend defaults to `cpu`; device index and threads are emitted only when configured. Binary resolves from `AUDIOCPP_CLI` env or PATH; missing binary, non-zero exit, or timeout fails the request (no silent fallback, §12.4).
S3. Results carry provider `audiocpp`, model (request model or family), seed (request or voice), audio SHA-256, and duration measured from the produced WAV. ASR prefers the `--text-out` file and falls back to trimmed stdout, mirroring the upstream "also printed to stdout" behavior.
S4. Devices parser fix: upstream `--list-devices --json` prints `{"schema_version":1,"devices":[{backend,registry,index,name,description,type,…}]}` (docs/usage.md "Listing Devices"), not a bare array. The parser now reads the `devices` array (keeping bare-array tolerance), mapping device display name from `description` (fallback `name`) and kind from `type`.
S5. CLI: `audio tts --provider audiocpp --family <family> --model-path <path> [--backend cpu] [--threads n]`; missing family/model-path or binary exits `5`. The cache key records provider `audiocpp` with the model path as model component.
S6. No build runs on the recovery machine (see Engram `policy/no-installs-this-machine`); verification is GitHub CI `gradlew build` on Ubuntu and Windows. Continuation is standing instruction: "Hazlo, seguí y no pares a menos que sea necesario" (2026-12-07).

## Tasks

| ID | Spec | Route | Status | Evidence |
|---|---|---|---|---|
| T1 | S1–S3 | inline | completed | `AudioCppCliProvider` behind injectable `CommandRunner` (commit `c34338c`) |
| T2 | S4 | inline | completed | Devices parser to upstream `{devices:[...]}` schema with array tolerance (commit `c34338c`) |
| T3 | S5 | inline | completed | `audio tts --provider audiocpp` wiring + README (commit `c34338c`) |
| T4 | S1–S6 | inline | completed | RED run `47809618977`; GREEN run `47810855989` Ubuntu+Windows at `89181cb` (fix `89181cb`) |

## Log

L1 (user, verbatim, 2026-12-07): "Sigue" — continue Phase 2 under the standing instruction "Hazlo, seguí y no pares a menos que sea necesario".
L2 (assistant): The recovered payload contains no audiocpp usage (the legacy farm ran on z-ai), so the contract was taken from upstream documentation fetched this session: audio.cpp README CLI shape (`--task tts|asr --family --model [--backend] [--mode]`) and `docs/usage.md` common options (`--device`, `--threads`, `--seed`, `--language`, `--text`, `--voice-id`, `--voice-ref`, `--out`, `--audio`, `--text-out`) plus the `--list-devices --json` schema (`{schema_version, devices[{backend, name, description, type, …}]}`). That schema also exposed a latent bug in our `AudiocppDevices` parser (it expected a bare array); this unit fixes it to the object schema with array tolerance.
L3 (assistant): Tests-first commit observed RED in CI run `47809618977` (unresolved `AudioCppCliProvider`). Implementation in `c34338c`; one test-helper fix followed in CI (`89181cb`: stub runner looked for `-o` while audio.cpp uses `--out`, so the WAV was never written). GREEN: CI run `47810855989`, `gradlew build` success on Ubuntu and Windows. Stub tests pin the upstream argv (task/family/model/backend/seed/text/voice-id/out, optional device/threads), result SHA/duration from the produced WAV, missing-binary and non-zero-exit failures, ASR `--text-out` reading with stdout fallback, and both devices-JSON schemas. No local build was run per `policy/no-installs-this-machine`.
