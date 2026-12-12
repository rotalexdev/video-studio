# Parity: live sources + handles (T40/T41) — Phase 6 tool port

Objective: port legacy `scripts/fuentes_vivas.py` (T40) and `scripts/handles.py` (T41) to Kotlin behind `video-studio verify sources` and `video-studio verify handles`, with injected HTTP fetchers and classification rules identical to the legacy tools.
Branch: `feat/parity-live-sources`.
Test runner: Gradle + CI only (fetchers are faked in tests; no network).

## Specs

S1. **Sources (T40):** collect cited URLs from `reportes/verificacion-*.json` (both the Kotlin `sources` and legacy `fuentes` shapes), probe each once, classify `alive` (2xx), `dead` (404/410 → FAIL `V1-fuente-muerta` per claim), `inconclusive` (403/429/999/other), `no-network`, and `redirects` (3xx with a changed final URL noted). Empty URL set warns `V0-sin-fuentes`. The T12 reports are never mutated.
S2. **Handles (T41):** planned handles from `bio_por_cuenta` (legacy `cuentas.yml`; missing file degrades to an empty map) probed on TikTok/Instagram/YouTube: 404 → `free-probable`, 200 with soft-404 page patterns → `free-probable`, Instagram login wall → `inconclusive`, 200 with content → `taken-probable`, anti-bot codes and network errors → inconclusive/no-network. Blank handle → FAIL `H1-sin-handle`; free/taken verdicts warn `H2-libre`/`H3-ocupado`; no bios → AVISO `H0-sin-bios`.
S3. **Transport:** production uses the JDK HttpClient (browser UA, redirects followed, ranged light GET for sources, 200k body cap for handles); every failure degrades to the conservative classes above. `--gate` exits 1 on FAIL findings (dead sources / missing handles).
S4. No regressions: full build matrix, parity and acceptance stay green.

## Tasks

| ID | Specs | Route | Status | Evidence |
|---|---|---|---|---|
| T1 | S1–S3 | inline | done | `LiveSourceChecker` + `HandleChecker` + `JdkHttpFetcher` + domain models + unit tests (classification tables, V/H findings, both report shapes, soft-404/login-wall patterns, aggregation) |
| T2 | S3 | inline | done | `verify sources` + `verify handles` commands wired in `Main.kt` + manual inventory entries |
| T3 | S4 | inline | done | PR #111 squash `267c145`; main CI 48950194613 success |

## Log

L1 (assistant): Twenty-fifth Phase 6 parity unit (two tools, shared HTTP boundary). Also closes `parity-radar.md` T3 (PR #108; main CI 48921530645 success).
