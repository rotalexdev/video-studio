# Audio TTS wiring + voice commands (Phase 2)

Objective: Wire the Phase 2 foundations into usable commands: `voice list/show/test` over the bundled profiles and `audio tts` synthesizing through the mock provider with the verified cache in front.
Branch: `feat/audio-tts`.
Delivery strategy: `ask-on-risk`.
Test runner: Gradle `test` (JUnit 5 + `kotlin.test`) via GitHub CI only; no toolchain is installed or run on the recovery machine.

## Specs

S1. Command tree (PLAN §10): `voice list/show/test` and `audio tts/asr/align/doctor/models/install/bench`. This unit delivers `voice list`, `voice show <id>`, `voice test <id>`, and `audio tts`; the remaining audio subcommands land in later Phase 2 units.
S2. `voice list` prints the bundled legacy profiles (id, label, voice, speed, wpm); `voice show <id>` prints one profile; `voice test <id>` reports availability through `VoicePort.test`. Unknown voice ids exit `5`. `--json` emits the profile(s) as JSON.
S3. `audio tts --voice <id> --text <text> --out <wav> [--seed n] [--speed x] [--cache-dir <dir>] [--no-cache] [--json]` resolves the voice from the bundled profiles (unknown → exit `5`), synthesizes through the mock provider (§12.3) unless the verified cache hits (§12.5 "Hit: reused without calling the provider; sha256 verified"), writes the WAV to `--out`, and reports provider/model/seed/sha256/duration plus cache hit or miss (§12.4 step 6). Default cache root is `<workspace>/cache/audio`; `--no-cache` bypasses both read and write.
S4. The cached path is shared logic, not CLI glue: `AudioTtsService` returns the result together with its cache-hit flag, and `AudioCache` exposes a metadata-backed result reconstruction (the stored audio SHA-256 must verify, otherwise it is a miss and the provider runs).
S5. No build runs on the recovery machine (see Engram `policy/no-installs-this-machine`); verification is GitHub CI `gradlew build` on Ubuntu and Windows. Low-risk continuation decisions are taken without asking, per "Sigue, sin preguntarme las cosas que no sean tan problemáticas" (2026-12-07).

## Tasks

| ID | Spec | Route | Status | Evidence |
|---|---|---|---|---|
| T1 | S3, S4 | inline | pending | `AudioTtsService` + cache result reconstruction in `core/engine` |
| T2 | S2 | inline | pending | `voice list/show/test` CLI |
| T3 | S3 | inline | pending | `audio tts` CLI + README |
| T4 | S1–S5 | inline | pending | Service tests (hit/miss/bypass); CI green; merge on green |

## Log

L1 (user, verbatim, 2026-12-07): "Continue" — continue Phase 2 under the standing instruction "Sigue, sin preguntarme las cosas que no sean tan problemáticas".
L2 (assistant): Scoped from PLAN §10 (voice list/show/test; audio tts/asr/align/doctor/models/install/bench), §12.3 (MockProvider), §12.4 step 6 (result always carries provider/model/seed/sha256/durationS/metrics), and §12.5 (cache hit reuses without calling the provider). Real providers stay blocked on the external-binary decision, so this unit wires mock + cache end to end and exposes the voice catalog commands.
