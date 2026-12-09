# Studio hardening P1: body/zip limits + fail-closed bind (Phase 4)

Objective: close the P1 items recorded in PLAN §18 before any tunnel exposure — cap request bodies everywhere, bound zip import decompression (no zip bombs), and refuse to bind beyond loopback without a session token.
Branch: `feat/studio-hardening`.
Test runner: Gradle + CI only; oversized-body tests run against the Ktor test host.

## Specs

S1. **Body limits.** Every route that reads a request body is capped: JSON APIs (projects, render, export, account create/update, audio TTS/ASR) at 1 MiB / 16 MiB for audio bodies, and the account zip import at 10 MiB (raw bytes). Over-limit bodies answer `413` with an `ApiError` JSON body and are never decoded or processed. Reading stops at the limit (the reader aborts instead of buffering unbounded input).

S2. **Zip import limits** (`FileAccountStore.readZip`): at most 256 entries, at most 5 MiB uncompressed per entry, at most 20 MiB uncompressed total. Violations throw `IllegalArgumentException` with an explicit message — the API maps them to `400` (already the import contract), and the CLI surfaces the same message. Counting happens while streaming; an over-limit entry aborts mid-read instead of materializing.

S3. **Fail-closed bind.** `StudioServer.start()` refuses to start when the bind host is not loopback (`127.0.0.1`, `localhost`, `::1`) and the token is null/blank (`IllegalStateException` naming the requirement). The CLI always resolves a token, so `serve`/`studio serve` behavior is unchanged; the guard protects direct embeddings of `StudioServer`.

S4. No behavior change under the limits: all existing API tests (projects, jobs, accounts round-trips, audio, export), the account zip round-trip, and the acceptance job stay green.

## Tasks

| ID | Specs | Route | Status | Evidence |
|---|---|---|---|---|
| T1 | S1–S3 | inline | completed | RED run `48363499734`: absent limits/guard (413 + host assertions fail) |
| T2 | S1–S3 | inline | completed | Limited readers on every body route, zip streaming limits, `requireTokenForHost` in `start()` (commits `3199eb4`, `3f82836`) |
| T3 | S1–S4 | inline | completed | CI green `48365412813` (Ubuntu+Windows+acceptance); README; PR; merge on green |

## Log

L1 (assistant): Scope is exactly the P1 list recorded in PLAN §18: body-size limits, zip import entry/size limits, fail-closed non-loopback bind without token. Security headers (P2) and rate limiting stay deferred.

L2 (assistant): GREEN `48365412813`. Limits: JSON bodies 1 MiB, audio bodies 16 MiB, account zip import 10 MiB raw / 256 entries / 5 MiB per entry / 20 MiB total uncompressed, counted while streaming. Over-limit answers 413 before any decoding. `serve` is unaffected (it always resolves a token); the fail-closed check protects direct `StudioServer` embeddings.
