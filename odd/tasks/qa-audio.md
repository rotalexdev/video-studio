# QA audio (Phase 2, T28)

Objective: Add `qa audio` to the CLI, porting the legacy `qa_audio.py` (T28) package QA so per-beat WAVs are checked for integrity, truncation, abrupt cuts, and clipping before publishing.
Branch: `feat/qa-audio`.
Delivery strategy: `ask-on-risk`.
Test runner: Gradle `test` (JUnit 5 + `kotlin.test`) via GitHub CI only; no toolchain is installed or run on the recovery machine.

## Specs

S1. "`qa_audio.py` | T28 | Audio QA | `audio/qa` + `cli qa audio` | 2/6 | WAV, silence, clipping." For each package in `salidas/` whose `manifest.json` `guion.sha256` matches its script file (stale packages only with `--all`), analyze every `audio.per_beat` wav: A1 integrity (wav duration vs manifest `duracion_s`, tolerance 0.05 s; missing wav and unreadable format are FAILs), A2 truncation autocalibrated per package (effective wpm from the package audio vs declared `voz.wpm_est`; beat real/expected <60% FAIL `A2-truncado`, <78% WARN `A2-corto`, beats under 4 words skipped; drift >15% WARN `A2b-velocidad`), A3 abrupt cut (final 120 ms RMS >18% of global RMS with <10% tail silence → WARN `A3-corte`), A4 clipping (peak ≥98% full scale → FAIL `A4-clip`), A5 tail silence ratio over the last 300 ms reported per beat.
S2. WAV stats mirror `wav_analizar()`: PCM16 mono/stereo (stereo mixed down truncating toward zero), duration/peak/dBFS values rounded as the legacy (3/4/1 decimals), final-RMS ratio, tail-silence percentage, rate, channels. Non-16-bit samples are an `A1-formato` finding, not a crash.
S3. Operator exceptions (`reportes/qa_audio_excepciones.yml`, `{pkg, beat, regla, nota}`) turn a matching FAIL (pkg prefix of the detail + rule, as in the legacy matcher) into ACCEPTED with its note preserved; a package whose FAILs are all accepted reports `OK-accepted`. Severities are canonical `FAIL`/`WARN`/`ACCEPTED`.
S4. CLI: `qa audio [--legacy <dir>] [--all] [--gate] [--json]`. The payload defaults to the workspace root. `--gate` exits `1` when any FAIL finding exists; missing payload structure degrades to zero packages instead of invented data. Report rows keep per-beat stats (duration, peak, RMS, tail silence, words, duration ratio).
S5. No build runs on the recovery machine (see Engram `policy/no-installs-this-machine`); verification is GitHub CI `gradlew build` on Ubuntu and Windows. Low-risk continuation decisions are taken without asking, per "Sigue, sin preguntarme las cosas que no sean tan problemáticas" (2026-12-07).

## Tasks

| ID | Spec | Route | Status | Evidence |
|---|---|---|---|---|
| T1 | S2 | inline | completed | `WavAnalyzer` PCM16 stats in `core/engine` (commit `63b21ba`) |
| T2 | S1, S3 | inline | completed | `AudioQaAnalyzer` rules A1–A5 + exceptions (commit `63b21ba`) |
| T3 | S4 | inline | completed | `qa audio` CLI + README (commit `63b21ba`) |
| T4 | S1–S5 | inline | completed | RED run `47784786018`; GREEN run `47786335628` Ubuntu+Windows at `46f9ff7` (fixes `200d2f5`, `46f9ff7`) |

## Log

L1 (user, verbatim, 2026-12-07): "Aigue" (continue), under the standing instruction "Sigue, sin preguntarme las cosas que no sean tan problemáticas".
L2 (assistant): Read the legacy contract end to end: `qa_audio.py` (273 lines; A1 integrity, A2 autocalibrated truncation with drift warning, A3 abrupt cut, A4 clipping, A5 tail silence; exceptions file downgrades FAIL→ACEPTADA) and the golden `reportes/qa_audio.json` (6 packages, 31 beats, 0 FAIL, 1 ACCEPTED, 9 WARN). The real per-beat WAVs total 8.6 MB, so parity is proven with synthetic WAV fixtures per rule instead of committing megabytes of audio. Noted the legacy `bloque_produccion`-style latent issue does not apply here; `paquetes_vigentes()` skips unreadable manifests entirely, which the port keeps.
L3 (assistant): Tests-first commit observed RED in CI run `47784786018` (unresolved `WavAnalyzer`). Implementation in `63b21ba`; two compile fixes followed in CI (`200d2f5` missing `LegacyScriptReader` import, `46f9ff7` cross-module smart cast on the finding note). GREEN: CI run `47786335628`, `gradlew build` success on Ubuntu and Windows. Synthetic-WAV tests pin each rule: clean package (ratio 1.0), truncation at 59% FAIL, clipping, integrity mismatch, missing wav, abrupt-cut WARN, stereo mixdown, 8-bit rejection, exception downgrade to ACCEPTED with `OK-accepted` state, and stale-package exclusion/inclusion. Severities are canonical `FAIL`/`WARN`/`ACCEPTED`; the legacy exception matcher (pkg prefix + rule, beat field unused) is preserved. No local build was run per `policy/no-installs-this-machine`.
