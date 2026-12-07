# Audio bench (Phase 2)

Objective: Add `audio bench` measuring TTS runs (wall time, audio duration, RTF) per provider, with medians — the measurement surface the Phase 2 acceptance spikes will use.
Branch: `feat/audio-bench`.
Delivery strategy: `ask-on-risk`.
Test runner: Gradle `test` (JUnit 5 + `kotlin.test`) via GitHub CI only; no toolchain is installed or run on the recovery machine.

## Specs

S1. Command tree (PLAN §10): `audio tts/asr/align/doctor/models/install/bench`. This unit delivers `bench`; `align` remains for a later unit.
S2. Bench semantics: each run synthesizes the same request directly through the selected `TtsPort` (no cache — bench measures the provider, not the cache), timing wall-clock around the call with an injectable ticker. Per run it reports audio duration (measured from the produced WAV by the provider), wall time, and RTF (wall ÷ audio duration, the audio.cpp server's own definition). The report aggregates the upper-median duration and RTF across runs.
S3. CLI: `audio bench --provider <name> --voice <id> --text <text> [--runs <n>] [--seed] [--speed] [--family] [--model-path] [--backend] [--threads] [--base-url] [--model] [--api-key-env] [--json]`. Provider and voice resolution go through `AudioProviderFactory` and the bundled profiles (unknown voice/provider/config → exit `5`); a provider failure exits `1`. `--runs` defaults to 3 and must be at least 1.
S4. No build runs on the recovery machine (see Engram `policy/no-installs-this-machine`); verification is GitHub CI `gradlew build` on Ubuntu and Windows with a fake provider and ticker — no synthesis runs locally. Continuation is standing instruction: "Hazlo, seguí y no pares a menos que sea necesario" (2026-12-07).

## Tasks

| ID | Spec | Route | Status | Evidence |
|---|---|---|---|---|
| T1 | S2 | inline | pending | `AudioBench` engine service + domain report |
| T2 | S3 | inline | pending | `audio bench` CLI + README |
| T3 | S1–S4 | inline | pending | Fake-provider/ticker tests; CI green; merge on green |

## Log

L1 (user, verbatim, 2026-12-07): "segui" — continue Phase 2 under the standing instruction "Hazlo, seguí y no pares a menos que sea necesario".
L2 (assistant): Scoped from PLAN §10 (`audio …/bench`) and the audiocpp server timing definitions fetched last unit (`rtf` = inference wall time ÷ audio duration, `wall_ms`/`audio_duration_ms` response headers). Bench bypasses the cache on purpose (it measures the provider) and takes an injectable ticker so tests are deterministic without any real synthesis.
