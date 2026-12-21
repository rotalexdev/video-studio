# Studio API rate limiting (idea 44): per-IP, per-token, failed-auth buckets

Branch: `feat/studio-rate-limit` from `main@5e038e3` (after #162). One PR, subject-only commits, empty body. Test runner: `./gradlew :studio:server:test` (JUnit Jupiter, `testApplication`).

## Specs

S1: `RateLimitConfig(perIp=600, perToken=1200, failedAuth=30, window=60s, trustProxy=false)` validated >=1 / window>=1000; 0 is config error, no disabled mode.
S2: `StudioRateLimiter` fixed-window per key, injected clock, thread-safe atomic acquire, bounded maps (10k keys/bucket, prune expired, fail-closed 429 when full), token keys are SHA-256 hex only.
S3: HTTP order: exemption -> per-IP -> failed-auth wraps token check (401 consumes, exhausted -> 429 instead; valid token never blocked by failed-auth; missing token counts) -> per-token when header present. Over limit: 429 + ApiError("rate limit exceeded") + Retry-After whole seconds min 1, never revealing bucket.
S4: Exempt always: GET /api/health, GET /, GET /assets/{path...}, root bundle files, GET /assets/i18n/{lang}. SSE counts once at connect.
S5: Client IP = remote address by default; --trust-proxy on -> first parseable X-Forwarded-For entry else remote; malformed falls back, never 500. authToken==null: only per-IP applies.
S6: CLI flags --rate-limit-ip/--rate-limit-token/--rate-limit-auth/--trust-proxy validated (bad -> ProgramResult(5)); startup echo line; docs updated; token contract byte-identical.

## Tasks

- T1 | S3,S4,S5,S6 | RED HTTP tests (§3.5 items 5-11) in new test file | inline | done (1d5a1d6)
- T2 | S3,S4,S5 | Ktor plugin install in registerStudioRoutes + StudioServer threading | inline | done (2fa5e7a)
- T3 | S6 | CLI flags + echo + docs | inline | done (a6ca612)
- T4 | S2 | Unit tests already merged (StudioRateLimitTest) stay green | inline | done (merged in #162)
- T5 | S6 | lint local, CI green, PR #163 | inline | done (2c6ce14)

## Log

L1: Owner prompt batch 3, Deliverable B. Limiter core + unit test drafted during A review and merged in #162 (ea65487/5ea2bc2/095ad01); HTTP integration is this PR.

L2: 2026-12-21 detekt baseline churn. The plugin renders function baseline IDs from the source parameter list; the local CLI and the plugin disagreed, so ~10 rounds of hand-written baseline keys failed in CI. Resolution: the public wrapper keeps its 8 params (tests use named args) but carries `@Suppress("LongParameterList")`, the route body moved to a suppressed private impl, and all stale `registerStudioRoutes` baseline entries were removed (baseline 109 entries, otherwise main form).
L3: 2026-12-21 ktlint baseline is line-keyed. Adding the `@Suppress` line shifted baselined violations in StudioServer.kt. Regenerated the module baseline from the whole module and verified per-file rule sets were identical (611 -> 611, only line shifts), then confirmed `ktlint --baseline` exits 0.
L4: 2026-12-21 SSE test needed explicit `kotlinx.coroutines` imports (`launch`, `cancel`, `CoroutineScope`, `Dispatchers`, `CompletableDeferred`); plain `async` is deprecated in this Ktor test context. CI compile now passes.
L5: 2026-12-21 fixed 3 detektTest findings in the new HTTP test (two @Suppress("RedundantSuspendModifier") matching repo test convention; CoroutineScope(EmptyCoroutineContext) instead of Dispatchers.Default) and two real logic bugs the earlier red runs had masked: failed-auth budget was never consumed (recordFailedAuth unreachable, dead failedAuthExhausted removed) and the 429 interceptor did not finish() so the route kept running. SSE test switched to perIp=2 because POST /api/render already consumes a slot. CI on 2c6ce14: build ubuntu/windows, arm64, acceptance, parity and web e2e all pass; android e2e rerun after the known emulator ANR flake (server echo confirmed the rate-limit defaults).
