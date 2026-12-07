# Audio foundations (Phase 2)

Objective: Lay the Phase 2 audio foundations — ports, model catalog, legacy voice profiles, deterministic mock TTS, and the audio cache — without any real provider, binary, or model download.
Branch: `feat/audio-foundations`.
Delivery strategy: `ask-on-risk`.
Test runner: Gradle `test` (JUnit 5 + `kotlin.test`) via GitHub CI only; no toolchain is installed or run on the recovery machine.

## Specs

S1. "Delivery: ports, catalog, hardware, providers (mock, z-ai, audio.cpp CLI/server, OpenAI-compatible), cache, voice profiles, `audio doctor/models/tts/asr`, `qa audio`." This unit delivers the foundation slice: the §12.1 ports (`TtsPort`, `AsrPort`, `AlignmentPort`, `VoicePort`, suspend signatures), the §9.8 catalog shape, voice profiles, the mock provider, and the cache. Real providers (z-ai, audio.cpp, OpenAI-compatible), hardware probing, and `qa audio` land in later Phase 2 units.
S2. Catalog: `catalog/models.yml` (§9.8) bundled verbatim from the plan example — version 1, role `tts.es.narrative` with candidates `[audiocpp:kokoro-es, openai:gpt-4o-mini-tts, zai:tongtong]`, constraints `{language: es, commercial: true}`, default `audiocpp:kokoro-es`; providers `audiocpp` (audiocpp-cli, priority 10), `openai` (openai-compatible, priority 20), `zai` (z-ai-cli, priority 30). An external catalog file in the same shape can replace the bundled one.
S3. Voice profiles: the legacy `voces.yml` shipped byte-identical as a resource and parsed into canonical `VoiceProfile`s — `em_alex` (label `Alex — feroz`, voice `tongtong`, speed 1.5, wpm 166), `em_santa` (1.3, 150), `ef_dora` (1.4, 156) — provider `zai`, sample rate 24000. Legacy ids are preserved (§9.5).
S4. Mock provider (`MockProvider`, kind `mock`): deterministic sine-wave WAV (PCM 16-bit, 24000 Hz, mono) whose duration derives from the text word count and the voice rate (scaled by requested/voice speed), frequency derived from the request key hash, amplitude 12000. Same request → same bytes and SHA-256; the result carries provider, model, seed, sha256, durationS, and metrics (§12.4 step 6).
S5. Cache (§12.5): key `sha256(provider|model|voice|speed|seed|text|format|sampleRate)` with effective defaults resolved from the request/voice; files at `<root>/<prefix>/<key>.wav` + `<key>.json` metadata. A hit reuses the bytes only when the stored audio SHA-256 verifies; tampered or incomplete entries are misses.
S6. CLI: `audio models [--catalog <file>] [--json]` lists roles (default + candidates) and providers (id/kind/priority) from the bundled or given catalog. Missing catalog exits `5`. No build runs on the recovery machine (see Engram `policy/no-installs-this-machine`); verification is GitHub CI `gradlew build` on Ubuntu and Windows. Low-risk continuation decisions are taken without asking, per "Sigue, sin preguntarme las cosas que no sean tan problemáticas" (2026-12-07).

## Tasks

| ID | Spec | Route | Status | Evidence |
|---|---|---|---|---|
| T1 | S1–S3 | inline | completed | Domain audio types + suspend ports + catalog/voice loaders (commit `49ec799`); `kotlinx-coroutines-core` 1.10.2 in local catalog |
| T2 | S4, S5 | inline | completed | `MockProvider` deterministic WAV + verified `AudioCache` (commit `49ec799`) |
| T3 | S6 | inline | completed | `audio models` CLI + README (commit `49ec799`) |
| T4 | S1–S6 | inline | completed | RED run `47761809712`; GREEN run `47762829676` Ubuntu+Windows at `9699017` (fixes `0a164ac`, `9699017`) |

## Log

L1 (user, verbatim, 2026-12-07): "Bueno seguimos" — continue with Phase 2 under the standing instruction "Sigue, sin preguntarme las cosas que no sean tan problemáticas".
L2 (assistant): Scoped Phase 2 from PLAN §12/§9.8 and the recovered payload: `skills/colab-farm/voces.yml` is the authoritative legacy voice table (em_alex/em_santa/ef_dora over z-ai `tongtong`, 24 kHz); no `model_specs` or catalog files exist in the payload, so the catalog starts from the PLAN §9.8 shape. First slice is foundations only — ports, catalog, voices, mock, cache — because real providers need external binaries/models that this low-resource recovery machine must not install or download. `kotlinx-coroutines-core` is added to the local version catalog for the suspend ports and `runBlocking` tests.
L3 (assistant): Tests-first commit observed RED in CI run `47761809712` (unresolved audio types). Implementation in `49ec799`; two compile fixes followed in CI (`0a164ac` ByteArray default, `9699017` missing test import). GREEN: CI run `47762829676`, `gradlew build` success on Ubuntu and Windows. Bundled catalog matches PLAN §9.8 (role `tts.es.narrative`, providers 10/20/30); bundled voices parse the byte-identical legacy table; mock synthesis is byte-deterministic with a valid 24 kHz PCM16 WAV header; cache hits verify SHA-256 and tampered entries miss. No local build was run per `policy/no-installs-this-machine`.
