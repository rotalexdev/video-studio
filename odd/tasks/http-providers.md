# HTTP audio providers (Phase 2)

Objective: Add the two HTTP providers — audio.cpp server and OpenAI-compatible — over a shared injectable HTTP transport, so TTS/ASR work against any OpenAI-shaped speech endpoint without new dependencies.
Branch: `feat/http-providers`.
Delivery strategy: `ask-on-risk`.
Test runner: Gradle `test` (JUnit 5 + `kotlin.test`) via GitHub CI only; no toolchain is installed or run on the recovery machine.

## Specs

S1. "`AudioCppServerProvider` | `audiocpp-server` | OpenAI-compatible HTTP: `/v1/audio/speech`, `/v1/audio/transcriptions`, `/v1/tasks/run`" and "`OpenAiCompatibleProvider` | `openai-compatible` | Any compatible endpoint (OpenAI, LocalAI, etc.); configurable base URL/model/voice." Upstream audiocpp server contract (fetched this session from `app/server/api.md`): `POST /v1/audio/speech` JSON `{model, input, voice, speed?, seed}` returns WAV bytes by default; `POST /v1/audio/transcriptions` accepts `multipart/form-data` `{model, file, language}` and returns JSON `{text, …}`; errors return `{error:{message,type}}` with the HTTP status.
S2. Transport is JDK `java.net.http.HttpClient` behind an injectable `HttpTransport` (no new dependency; Context7 consulted for the Java HTTP client API). Requests carry a per-request timeout; the Authorization Bearer header is sent only when an API key is configured (audiocpp server has no built-in auth).
S3. Speech requests send `model` (request model, else configured default/model id, else an explicit failure — never a silent invention), `input`, `voice` (the profile voice id), `speed` only when explicitly requested, and `seed` only for the audiocpp server provider (its documented top-level field). Results measure duration from the returned WAV and carry provider/model/seed/sha256 (§12.4 step 6).
S4. Transcription uploads the WAV as a multipart `file` part with `model` and `language` fields and parses the JSON `text` field. Non-2xx responses fail with the status and the server error message when present; transport failures fail as request errors. There is no silent fallback to another provider inside a provider.
S5. CLI: `audio tts --provider audiocpp-server|openai --base-url <url> --model <id> [--api-key-env OPENAI_API_KEY]` behind the same verified cache. Defaults: audiocpp-server `http://127.0.0.1:8080`, openai `https://api.openai.com/v1` (or `OPENAI_BASE_URL`); audiocpp-server without `--model` exits `5`.
S6. No build runs on the recovery machine (see Engram `policy/no-installs-this-machine`); verification is GitHub CI `gradlew build` on Ubuntu and Windows with a stub transport — no server is contacted. Continuation is standing instruction: "Hazlo, seguí y no pares a menos que sea necesario" (2026-12-07).

## Tasks

| ID | Spec | Route | Status | Evidence |
|---|---|---|---|---|
| T1 | S1, S2 | inline | pending | `HttpTransport` + JDK implementation |
| T2 | S3, S4 | inline | pending | `OpenAiCompatibleProvider` + `AudioCppServerProvider` |
| T3 | S5 | inline | pending | `audio tts --provider` wiring + README |
| T4 | S1–S6 | inline | pending | Stub-transport tests; CI green; merge on green |

## Log

L1 (user, verbatim, 2026-12-07): "Sigue" — continue Phase 2 under the standing instruction "Hazlo, seguí y no pares a menos que sea necesario".
L2 (assistant): Fetched the upstream audiocpp server API reference (`app/server/api.md`): speech takes `{model, input, voice, seed, speed}` JSON and returns WAV by default; transcriptions accept multipart `{model, file, language}` and return `{text, timing}`; errors are `{error:{message,type}}`. Consulted Context7 for the Java HTTP client API before choosing JDK `java.net.http` behind an injectable transport, avoiding a new HTTP dependency on this low-resource machine.
