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

- T1 | S3,S4,S5,S6 | RED HTTP tests (§3.5 items 5-11) in new test file | inline | pending
- T2 | S3,S4,S5 | Ktor plugin install in registerStudioRoutes + StudioServer threading | inline | pending
- T3 | S6 | CLI flags + echo + docs | inline | pending
- T4 | S2 | Unit tests already merged (StudioRateLimitTest) stay green | inline | pending
- T5 | S6 | lint local, CI green, PR | inline | pending

## Log

L1: Owner prompt batch 3, Deliverable B. Limiter core + unit test drafted during A review and merged in #162 (ea65487/5ea2bc2/095ad01); HTTP integration is this PR.
