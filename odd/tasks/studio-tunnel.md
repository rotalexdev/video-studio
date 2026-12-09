# Studio tunnel: Cloudflare quick/named tunnel with stub launcher (Phase 4)

Objective: expose the studio through a Cloudflare tunnel on demand — `serve --tunnel quick|named` launches `cloudflared`, parses the public URL, prints it with the token warning, records `jobs/tunnel.json`, and closes the tunnel on exit. The token (always resolved by `serve`) remains mandatory for every API route; the P1 hardening already landed before this unit.
Branch: `feat/studio-tunnel`.
Test runner: Gradle + CI only; a fake launcher feeds canned cloudflared output lines — no cloudflared binary, no network in tests.

## Specs

S1. **Commands.** Quick: `cloudflared tunnel --url http://127.0.0.1:<port> --no-autoupdate`. Named: `cloudflared tunnel run <name>` (credentials live outside the repo, per §14.6). The first `https://<host>.trycloudflare.com` line (quick) or first `https://<url>` token (named) wins.

S2. **CLI surface.** `serve` gains `--tunnel quick|named` and `--tunnel-name <name>`. Invalid tunnel values and `named` without `--tunnel-name` exit `5` with guidance. With a tunnel active the server binds loopback (cloudflared forwards to it) regardless of `--public`; without a tunnel, `--public` keeps the current LAN bind behavior.

S3. **Record + lifecycle.** `CloudflareTunnel.start()` launches via the injected `TunnelLauncher`, waits up to a timeout for the URL, invokes `onUrl` once when found, and writes `<workspace>/jobs/tunnel.json` (`mode`, `url`, `name`, `localPort`, `startedAtEpochMs`; `url` null when nothing was detected). `close()` destroys the process; `serve` closes on shutdown (hook + finally around the blocking server start).

S4. **Warning.** When a URL is detected the CLI prints it plus the public-access warning (token required, rotates per session). Serve still prints the token line as today.

S5. No regressions: token auth, fail-closed bind guard (tunnel binds loopback, so the guard is satisfied), jobs/accounts/audio/export and acceptance stay green.

## Tasks

| ID | Specs | Route | Status | Evidence |
|---|---|---|---|---|
| T1 | S1–S3 | inline | completed | RED run `48383632210`: unresolved tunnel types |
| T2 | S1–S4 | inline | completed | `StudioTunnel.kt` (parser, process launcher, record), `serve` wiring (commit `3c8f8f2`) |
| T3 | S1–S5 | inline | completed | CI green `48384514620` (Ubuntu+Windows+acceptance); README; PR; merge on green |

## Log

L1 (assistant): PLAN §14.6 says the URL is stored in `jobs/<id>/tunnel.json`; the tunnel is session-scoped (not per render job), so this unit stores `<workspace>/jobs/tunnel.json` and records the deviation here rather than inventing a job id.

L2 (assistant): GREEN `48384514620` first try. Fake-launcher tests pin both commands, URL parsing per mode, the `jobs/tunnel.json` record (including the null-url timeout case), and close() destroying the handle. Deviation from the PLAN literal path noted in L1: session record lives at `jobs/tunnel.json`.
