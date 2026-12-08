# Studio audio API: TTS/ASR/models (§14.5) (Phase 4)

Objective: expose the engine audio ports over the studio API — `POST /api/audio/tts`, `POST /api/audio/asr`, `GET /api/audio/models` (plus `GET /api/audio/voices` for the picker) — token-guarded, with `audiocpp_server` never exposed directly (the studio calls Ktor, Ktor calls the local provider, §14.6).
Branch: `feat/studio-audio`.
Test runner: Gradle + CI only; no toolchain is installed or run on the recovery machine.

## Specs

S1. `GET /api/audio/models` answers `200` with the bundled `AudioCatalog` JSON (`version`, `roles` with role/candidates/default, `providers`). With defaults wired it contains role `tts.es.narrative` and provider `audiocpp`.

S2. `GET /api/audio/voices` answers `200` with the bundled `VoiceProfile` list JSON.

S3. `POST /api/audio/tts` accepts `{text, voiceId | voice, provider?, model?, baseUrl?, family?, modelPath?, apiKeyEnv?, speed?, seed?, format?, sampleRate?}`. `voiceId` resolves against the bundled voices; an explicit `voice` profile wins. It answers `200` with `{provider, model, seed, sha256, durationS, format, sampleRate, audioBase64}` (the CLI `audio tts --json` shape plus the audio). Blank text, a missing/unknown voice, malformed JSON, and provider configuration errors (`IllegalArgumentException` from the factory) answer `400`. Unspecified provider defaults to `mock`; synthesis goes through `AudioTtsService` with the workspace audio cache when wired from `StudioServer.start()`.

S4. `POST /api/audio/asr` accepts `{audioBase64, language?, model?, provider?, baseUrl?, family?, modelPath?, apiKeyEnv?}` and answers `200` with the `AsrResult` (`text`, `language`, `confidence`). Empty audio, invalid base64, malformed JSON, and provider configuration errors answer `400`. Unspecified provider defaults to `mock`, which the factory rejects for ASR with a helpful `400` naming the real options.

S5. Every audio route requires the session token exactly like projects/accounts/theme: `401` without/with a wrong `X-Studio-Token` when configured; `/api/health` stays public.

S6. Routes are registered by `registerStudioRoutes` with an injectable `StudioAudioServices` (defaults build the real `AudioProviderFactory`/`AudioTtsService` from bundled voices/catalog); `StudioServer.start()` wires the workspace cache.

S7. No regressions: health, projects, jobs, accounts, theme, assets/i18n, engines, and the acceptance job stay green.

## Tasks

| ID | Specs | Route | Status | Evidence |
|---|---|---|---|---|
| T1 | S1–S6 | inline | completed | RED run `48149526508`: unresolved `TtsApiRequest`/`AsrApiRequest` (routes absent) |
| T2 | S1–S6 | inline | completed | `StudioAudio.kt` routes + DTOs + `StudioAudioServices.defaults()`, wiring (commits `7ec5ea4`, `f62d034`) |
| T3 | S1–S7 | inline | completed | CI green `48150915041` (Ubuntu+Windows+acceptance); README audio API |

## Log

L1 (assistant): The browser cannot call local provider binaries, and `audiocpp_server` must never be exposed (§14.6), so audio crosses only this Ktor boundary. TTS answers JSON metadata plus base64 audio (mirroring `audio tts --json`) instead of a raw stream, because the shell needs sha256/duration alongside the bytes and deterministic tests need the exact shape.

L2 (assistant): Provider selection reuses `AudioProviderFactory` unchanged, including its env-based config (baseUrl/api key) and its `IllegalArgumentException` messages, mapped to `400`.

L3 (assistant): GREEN `48150915041` after one compile fix: the local error helper needed an `ApplicationCall` receiver (same pattern as accounts). Tests pin the wire shapes with fakes (voice resolution, explicit profile wins, base64 audio `AQID`, ASR language passthrough, factory `400`) and one defaults smoke test against the bundled catalog/voices. No provider binary runs in CI.
