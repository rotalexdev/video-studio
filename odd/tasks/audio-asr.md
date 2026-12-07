# Audio ASR wiring (Phase 2)

Objective: Add `audio asr` over the already-ported ASR providers and factor provider selection into a testable `AudioProviderFactory` shared with `audio tts`.
Branch: `feat/audio-asr`.
Delivery strategy: `ask-on-risk`.
Test runner: Gradle `test` (JUnit 5 + `kotlin.test`) via GitHub CI only; no toolchain is installed or run on the recovery machine.

## Specs

S1. Command tree (PLAN §10): `audio tts/asr/align/doctor/models/install/bench`. This unit delivers `audio asr <wav>`; `align` and `bench` remain for later units.
S2. `AudioProviderFactory` resolves a provider by name (`mock`, `zai`, `audiocpp`, `audiocpp-server`, `openai`) from one config object (family, model path, backend, threads, base URL, model, API key). Configuration errors are `IllegalArgumentException` with the CLI-facing message: missing z-ai/audio.cpp binary, audiocpp without family/model-path, audiocpp-server without model, mock for ASR (the mock has no ASR), unknown provider name.
S3. `audio asr --provider <name> [--family] [--model-path] [--backend] [--threads] [--base-url] [--model] [--api-key-env] [--language es] [--json] <wav>` transcribes through the selected `AsrPort` and prints the transcript (or the `AsrResult` as JSON). Missing input file or provider configuration exits `5`; a provider failure exits `1`.
S4. `audio tts` keeps its exact current behavior but resolves its provider through the same factory (regression-covered by the factory tests and the existing service/provider suites in CI).
S5. No build runs on the recovery machine (see Engram `policy/no-installs-this-machine`); verification is GitHub CI `gradlew build` on Ubuntu and Windows. Continuation is standing instruction: "Hazlo, seguí y no pares a menos que sea necesario" (2026-12-07).

## Tasks

| ID | Spec | Route | Status | Evidence |
|---|---|---|---|---|
| T1 | S2 | inline | pending | `AudioProviderFactory` + config in `core/engine` |
| T2 | S3, S4 | inline | pending | `audio asr` CLI, `audio tts` on the factory, README |
| T3 | S1–S5 | inline | pending | Factory tests; CI green; merge on green |

## Log

L1 (user, verbatim, 2026-12-07): "Sigue" — continue Phase 2 under the standing instruction "Hazlo, seguí y no pares a menos que sea necesario".
L2 (assistant): All four real providers already implement `AsrPort` (z-ai CLI, audio.cpp CLI, audio.cpp server, OpenAI-compatible — each stub-tested in its own unit), and `audio tts` inlines its provider selection in the CLI. This unit extracts that selection into a testable engine factory used by both commands, and adds the missing `audio asr` command on top. The mock deliberately has no ASR: factory ASR resolution for `mock` is a configuration error, not a silent empty transcript.
