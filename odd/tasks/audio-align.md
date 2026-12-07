# Audio align (Phase 2)

Objective: Complete the `audio` command tree with `audio align`, through the mock aligner and the audio.cpp server alignments endpoint.
Branch: `feat/audio-align`.
Delivery strategy: `ask-on-risk`.
Test runner: Gradle `test` (JUnit 5 + `kotlin.test`) via GitHub CI only; no toolchain is installed or run on the recovery machine.

## Specs

S1. Command tree (PLAN §10): `audio tts/asr/align/doctor/models/install/bench`. With this unit every `audio` subcommand exists. Alignment goes through the `AlignmentPort` (§12.1) resolved by `AudioProviderFactory.createAlign`.
S2. Mock alignment (`MockProvider` now also implements `AlignmentPort`): the known text's words are split evenly over the WAV duration measured from the actual audio bytes, so mock pipelines can exercise alignment-dependent code deterministically. Empty text yields no segments; unreadable audio fails as a provider error, never as empty segments.
S3. Audio.cpp server alignment: `POST /v1/audio/alignments` multipart `{model, file, text, language}` (upstream `app/server/api.md`, fetched this session), response `{text, language, words[]}` where each word carries `word`, `confidence`, and sample offsets with second timestamps when the model produces them. Seconds are read from `start`/`end` when present, else converted from `start_sample`/`end_sample` using the response `sample_rate` or the WAV rate. The CLI audiocpp align task is out of scope for this unit (its `--words-out` shape is not documented in the fetched usage guide beyond the option name).
S4. Factory: `createAlign` supports `mock` and `audiocpp-server` (requires `--model`); `zai`, `audiocpp`, and `openai` alignments are configuration errors naming the supported providers — never a silent empty alignment.
S5. CLI: `audio align <wav> --provider mock|audiocpp-server --text <text> [--model <id>] [--base-url <url>] [--language es] [--json]`. Missing input or provider configuration exits `5`; provider failures exit `1`. Output lines are `start-end word` with three-decimal seconds.
S6. No build runs on the recovery machine (see Engram `policy/no-installs-this-machine`); verification is GitHub CI `gradlew build` on Ubuntu and Windows with a stub transport — no server is contacted. Continuation is standing instruction: "Hazlo, seguí y no pares a menos que sea necesario" (2026-12-07).

## Tasks

| ID | Spec | Route | Status | Evidence |
|---|---|---|---|---|
| T1 | S2 | inline | pending | `MockProvider` alignment (even split over measured duration) |
| T2 | S3 | inline | pending | `AudioCppAlignProvider` over shared multipart builder |
| T3 | S4, S5 | inline | pending | Factory `createAlign` + `audio align` CLI + README |
| T4 | S1–S6 | inline | pending | Mock/server/factory tests; CI green; merge on green |

## Log

L1 (user, verbatim, 2026-12-07): "segui" — continue Phase 2 under the standing instruction "Hazlo, seguí y no pares a menos que sea necesario".
L2 (assistant): Contract from the upstream server API reference fetched earlier and re-checked this session: `POST /v1/audio/alignments` takes multipart `{model, file, text, language}`, the model must be configured `task: "align"`, and the `Alignment` response carries `words` (`word`, `start_sample`, `end_sample`, `confidence`) with timestamps in seconds plus sample offsets. The audiocpp CLI align path (`--words-out`) is not documented in the fetched usage guide, so this unit wires the documented server endpoint plus the mock aligner, and refuses the other providers explicitly instead of guessing their output shape.
