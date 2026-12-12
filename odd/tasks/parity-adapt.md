# Parity: adapt (T32) — Phase 6 tool port

Objective: port legacy `scripts/adaptador.py` (cross-account adaptation drafts with destination CTA from the vault and per-beat bible review) to Kotlin behind `video-studio script adapt [--legacy <payload>] [--words <file>] [--escribir <slug>:<cuenta>] [--gate] [--json]`.
Branch: `feat/parity-adapt`.
Test runner: Gradle + CI only.

## Specs

S1. **Review:** each beat voice is checked against the destination bible (T14: avoided vocab and forbidden phrases as normalized substrings) and the word filter (T13 blocking terms with the destination whitelist), reusing the shared `AbHookPlanner.check`; flags keep the legacy reasons (`blocking filter (T13)`, avoided vocab, forbidden phrases). Texts are never rewritten silently.
S2. **Feasibility:** per origin script × destination account (≠ origin): beats to review, destination CTA availability (most-used validated CTA of the destination from the T21 vault: most sources, then normalized text) and verdict `clean` / `needs-review` / `no-cta-in-vault`.
S3. **Draft (`--escribir <slug>:<cuenta>`):** writes `adaptaciones/guion-<stem>-<destino>.yaml` in the legacy YAML shape with the destination account, the CTA beat replaced by the destination vault CTA (marked `cta_origen: vault:<destino>`), the `adaptacion` block (state, origin, date, note, per-beat review flags) and a final blocking-term verification over the draft voices. Findings: `A2-sin-cta` AVISO without vault CTA, `A1-bloqueante` FAIL when blocking terms survive, `A3-revision-pendiente` AVISO with the flagged-beat count; vault structural findings (B1/B2) ride along in write mode only, like the legacy tool. Invalid slug/account exits 5.
S4. No regressions: full build matrix, parity and acceptance stay green.

## Tasks

| ID | Specs | Route | Status | Evidence |
|---|---|---|---|---|
| T1 | S1–S2 | inline | done | `AccountAdapter` + domain models + unit tests (review flags, CTA selection, feasibility verdicts, draft YAML, blocking scan) |
| T2 | S3 | inline | done | `script adapt` command wired in `Main.kt` + manual inventory entry |
| T3 | S4 | inline | done | PR #102 squash `81cb14f`; main CI 48909846522 success |

## Log

L1 (assistant): Sixteenth Phase 6 parity unit, built on the T21 vault port. Also closes `parity-router.md` T3 (PR #99; main CI 48900997611 success).
