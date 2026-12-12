# Parity: voiceprint (T18) — Phase 6 tool port

Objective: port legacy `scripts/voz_huella.py` (per-account voice fingerprint consistency check + live probe) to Kotlin behind `video-studio voice check` and `video-studio voice probe`, with V1–V4 rules and probe band/retry/rate-limit semantics matching the legacy tool.
Branch: `feat/parity-voiceprint`.
Test runner: Gradle + CI only (synthesis/ASR are injected fakes in tests).

## Specs

S1. **Check:** V1 FAIL per account whose voice alias is missing from `voces.yml`; V2 AVISO per fingerprint (zai voice + speed) shared by 2+ accounts; V3 FAIL per package field (vozId, zai_voice, speed, wpm_est) that differs from its account fingerprint exactly; V4 AVISO when a script's planning wpm drifts more than 10 from the account alias. Accounts are read from legacy `cuentas.yml` when present, else the canonical store; packages via the shared `ManifestIndex` (extended with the full voice block).
S2. **Probe:** synthesize the measurements reference phrase per account with the fingerprint voice/speed, retry once when the measured duration falls outside the ±25% calibration band, stop everything on rate limiting (exit 3), error/timeout rows otherwise; `--asr` adds the informative transcription round-trip (word-overlap coefficient with the legacy local normalizer). Durations come from the in-tree `WavAnalyzer` instead of ffprobe (documented deviation, same WAV measure). Exit 1 when any row is out of band.
S3. **Catalog:** fingerprint entries (zai voice, speed, wpm, measured duration) and the reference phrase are parsed from the payload `skills/colab-farm/voces.yml` when present, else the bundled resource.
S4. No regressions: full build matrix, parity and acceptance stay green.

## Tasks

| ID | Specs | Route | Status | Evidence |
|---|---|---|---|---|
| T1 | S1–S3 | inline | done | `VoiceprintChecker` (+ process providers) + domain models + unit tests (V1–V4, probe retry/band/rate-limit/error, ASR overlap, catalog parsing) |
| T2 | S1–S2 | inline | done | `voice check`/`voice probe` commands wired in `Main.kt` + manual inventory entries |
| T3 | S4 | inline | done | PR #113 squash `76ce34b`; main CI 48954016505 success |

## Log

L1 (assistant): Twenty-seventh Phase 6 parity unit — the last PLAN §16.2 tool row (voz_huella T18). Remaining: the three smoke scripts as JUnit coverage mapping. Also closes `parity-mediakit.md` T3 (PR #109; main CI 48924881087 success).
