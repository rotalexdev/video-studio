# Studio auth token (Phase 4)

Objective: Per-session token auth for the studio API (§14.6): `serve --token/--public`, constant-time comparison, generated token printed once; projects routes return 401 without/with a wrong token.
Branch: `feat/studio-auth`.
Delivery strategy: `ask-on-risk`.
Test runner: Gradle `test` (JUnit 5 + ktor test host) via GitHub CI only; no toolchain is installed or run on the recovery machine.

## Specs

S1. "Per-session token: `--token` or generated; printed once; compared in constant time." and "Default bind `127.0.0.1`; `--public` enables the tunnel and requires the token." (§14.6) The tunnel mechanism itself lands in a later unit; this unit ships token auth + bind selection (`--public` binds 0.0.0.0 and always resolves a token — supplied or generated-and-printed-once).
S2. Auth test (§14.7): "Auth test: no token → 401; invalid token → 401; valid token → 200." Header: `X-Studio-Token`. `/api/health` stays public (liveness); every projects route is protected when a token is configured. Without a configured token (embedded/dev use) routes stay open, preserving existing tests/callers.
S3. Generated tokens are 32 random bytes hex-encoded (64 chars) via `SecureRandom`; comparison uses `MessageDigest.isEqual` (constant-time).
S4. No build runs on the recovery machine (see Engram `policy/no-installs-this-machine`); verification is GitHub CI `gradlew build` on Ubuntu and Windows. Standing instruction: "Dale, me gustaría eso de los auth token, para mas seguridad. Bueno adelante" (2026-12-08).

## Tasks

| ID | Spec | Route | Status | Evidence |
|---|---|---|---|---|
| T1 | S2, S4 | inline | in progress | Auth HTTP tests + token generation test first; RED observed in CI |
| T2 | S1, S3 | inline | pending | Token guard in routes + `StudioServer(authToken)` |
| T3 | S1 | inline | pending | `serve --token/--public` + generated-token print + README |
| T4 | S1–S4 | inline | pending | CI green Ubuntu+Windows; PR; merge on green |

## Log

L1 (user, verbatim, 2026-12-08): "Dale, me gustaría eso de los auth token, para mas seguridad. Bueno adelante" — user wants the auth token shipped next, for more security.
L2 (assistant): Explored first: routes are registered in one place (`registerStudioRoutes`) with manual JSON, so a guard at each projects handler (health stays public) gives the §14.7 behavior with no plugin dependency. Server-constructor token stays nullable for embedded/test use; the CLI always resolves one (supplied or generated) so `serve` is authenticated by default.
