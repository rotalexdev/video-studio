# Security headers P2: nosniff + CSP on every studio response (Phase 4)

Objective: land the P2 hardening recorded in PLAN §18 — `X-Content-Type-Options: nosniff` and a Content-Security-Policy on every response the studio server emits — tuned to what the served shells and vendored engines actually need.
Branch: `feat/security-headers`.
Test runner: Gradle + CI only; header tests run against the Ktor test host.

## Specs

S1. Every response from `registerStudioRoutes` (API JSON, SSE, static files, errors) carries:
- `X-Content-Type-Options: nosniff`
- `Content-Security-Policy: default-src 'self'; script-src 'self' 'unsafe-inline' 'unsafe-eval' blob:; style-src 'self' 'unsafe-inline'; img-src 'self' data: blob:; font-src 'self' data:; connect-src 'self'; object-src 'none'; base-uri 'self'; frame-ancestors 'none'`

  Rationale: the Kotlin/JS shell and the vendored engines are classic scripts; engine/skiko payloads use `blob:` workers and eval-adjacent loaders in the web builds, fonts are embedded `data:` (fonts.css), and API/SSE are same-origin. No external origins are allowed.

S2. Implementation via Ktor `DefaultHeaders` plugin installed inside `registerStudioRoutes` (so tests and embedding hosts get identical behavior), depending on `ktor-server-default-headers` (catalog entry added).

S3. Tests pin both headers on `/api/health`, a JSON API route, and a static asset response; values match S1 exactly.

S4. No regressions: all existing server tests (auth, CRUD, jobs/SSE, accounts, audio, export, hardening limits), web distribution and acceptance stay green.

## Tasks

| ID | Specs | Route | Status | Evidence |
|---|---|---|---|---|
| T1 | S1–S3 | inline | completed | RED run `48523763243`: headers absent on all responses |
| T2 | S1–S2 | inline | completed | DefaultHeaders install + catalog dep (commits `38efea4`, `2fb1d86`) |
| T3 | S1–S4 | inline | completed | CI green `48525700429` (Ubuntu+Windows+parity+acceptance); PR; merge on green |

## Log

L1 (assistant): P2 from the PLAN §18 security record. The CSP is deliberately permissive only where the vendored engine runtime requires it (`unsafe-inline`/`unsafe-eval`/`blob:` for classic script loading and Skiko workers); tightening further is possible once the webApp fully replaces the legacy shell.

L2 (assistant): GREEN `48525700429`. Note: Ktor 3.6 has no `HttpHeaders.ContentSecurityPolicy` constant, so the literal header name is used. The CSP keeps `unsafe-inline`/`unsafe-eval`/`blob:` only where the classic-script engines and Skiko workers require them; tightening is revisited when the webApp replaces the legacy shell.
