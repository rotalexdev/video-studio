# Parity: verify claims (T12) — Phase 6 tool port

Objective: port legacy `scripts/verifica_datos.py` (numeric claim detection per script + web corroboration) to Kotlin behind `video-studio verify claims [--legacy <payload>] [--slug <slug>] [--nuevo <file>] [--max <n>] [--gate] [--json]`.
Branch: `feat/parity-verify`.
Test runner: Gradle + CI only (search is injected; tests never touch the network).

## Specs

S1. **Claim extraction:** patterns over beat voice/on_text exactly like the legacy (percent in on_text, `de cada`, multipliers duplica/triplica/…, digit runs, `veces` + number word); numbers from digit regex plus the Spanish number-word map (excl. un/uno/mitad for detection, included for values); topic tokens from the script tema; generic time/common tokens excluded from voice tokens. Internal-origin claims (`encuesta`, `nuestra`, `nuestro`, `del canal`) skip the web.
S2. **Corroboration:** query = normalized voice (130 chars) + first 3 topic tokens; a result confirms when it shares ≥3 topic tokens and the claim numbers (required hits = min(2, |nums|), with the legacy second-wave ≥1-hit confirmation), is doubtful on partial overlap, and otherwise the claim is `NO_SOURCE`. Real URLs beat google-goto redirects; at most 2 sources with 180-char snippets.
S3. **Search provider:** production shells out to the legacy `z-ai function -n web_search` CLI and parses its JSON array (name/url/snippet/host_name), degrading every failure to an empty result with a stderr aviso — never invented results. Tests inject fakes.
S4. **Outputs/gate:** per-script `reportes/verificacion-<slug>.json` written (stdout summary like the legacy); `--gate` exits 1 when any claim is `NO_SOURCE`. Unknown `--slug` exits 5. Non-numeric rows in the search layer never occur (results are data, not CSV).
S5. No regressions: full build matrix, parity and acceptance stay green.

## Tasks

| ID | Specs | Route | Status | Evidence |
|---|---|---|---|---|
| T1 | S1–S3 | inline | done | `ClaimVerifier` + `ProcessSearchProvider` + domain models + unit tests (patterns, numbers, internal skip, confirmed/doubtful/no-source, goto filtering, caps) |
| T2 | S4 | inline | done | `verify claims` command wired in `Main.kt` + manual inventory entry |
| T3 | S5 | inline | pending | CI green on PR; merge on green; main CI verified |

## Log

L1 (assistant): Twenty-fourth Phase 6 parity unit. Also closes `parity-skills.md`/`parity-dubbuild.md` T3 rows once their main CIs are confirmed green.
