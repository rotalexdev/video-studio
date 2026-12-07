# ZAI CLI provider (Phase 2)

Objective: Add `ZaiCliProvider` implementing `TtsPort`/`AsrPort` over the legacy `z-ai` CLI invocation, verified against a stub binary (the real binary is not installed on this machine).
Branch: `feat/zai-provider`.
Delivery strategy: `ask-on-risk`.
Test runner: Gradle `test` (JUnit 5 + `kotlin.test`) via GitHub CI only; no toolchain is installed or run on the recovery machine.

## Specs

S1. "`ZaiCliProvider` | `zai-cli` | `z-ai tts`/`z-ai asr`; byte-for-byte legacy parity." TTS invocation is exactly the legacy one (`scripts/colabfarm/calibrate.mjs`, `scripts/voz_huella.py`, `scripts/dub_probe.mjs`): `z-ai tts -i <text> -o <wav> -v <voice> -s <speed> -f wav`. ASR is `z-ai asr -f <wav>` with the JSON object in stdout parsed from the first `{` to the last `}`, reading `text` then `result` (legacy `asr_de()`).
S2. The binary resolves from `ZAI_BIN` when set, else PATH lookup for `z-ai` (shared `BinaryLocator`). A missing binary, a non-zero exit, or a timeout (legacy 120 s) fails the request with an `IllegalStateException` carrying the exit/stderr (rate-limit output mentioning 429/rate is called out in the message, as the legacy probes surface it). No silent fallback to another provider happens inside the provider (§12.4 fallback belongs to the resolver in a later unit).
S3. Results carry provider `zai`, model (request model or the voice id), seed, audio SHA-256, and duration measured from the produced WAV (never invented): §12.4 step 6.
S4. CLI: `audio tts --provider zai|mock` (default `mock`) selects the provider; the cache key records the real provider name. Unknown provider exits `5`; a missing z-ai binary exits `5` before any synthesis attempt. Real `z-ai` byte parity (Phase 2 acceptance) still requires the real binary on a capable machine and is not claimed by stub tests.
S5. No build runs on the recovery machine (see Engram `policy/no-installs-this-machine`); verification is GitHub CI `gradlew build` on Ubuntu and Windows. Continuation is standing instruction: "Hazlo, seguí y no pares a menos que sea necesario" (2026-12-07).

## Tasks

| ID | Spec | Route | Status | Evidence |
|---|---|---|---|---|
| T1 | S1–S3 | inline | pending | `ZaiCliProvider` + injectable `CommandRunner` |
| T2 | S4 | inline | pending | `audio tts --provider` wiring + README |
| T3 | S1–S5 | inline | pending | Stub-binary tests (args, sha, failures, ASR parse); CI green; merge on green |

## Log

L1 (user, verbatim, 2026-12-07): "Hazlo, seguí y no pares a menos que sea necesario" — execute Phase 2 continuation without stopping for non-problematic decisions.
L2 (assistant): Captured the exact legacy invocations: `calibrate.mjs`/`voz_huella.py`/`dub_probe.mjs` all run `z-ai tts -i <text> -o <wav> -v <voice> -s <speed> -f wav` (timeout 120 s in voz_huella), and `voz_huella.asr_de()` runs `z-ai asr -f <wav>` parsing the stdout JSON object's `text`/`result`. The provider takes an injectable command runner so tests pin the argv contract with a stub binary file writer instead of needing the real `z-ai` installed.
