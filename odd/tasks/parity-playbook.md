# Parity: playbook (T24) — Phase 6 tool port

Objective: port legacy `scripts/playbook.py` (per-account comment playbooks with bible tone, suggested pinned comment, response window, six templates per type and golden rules) to Kotlin behind `video-studio playbook [--legacy <payload>] [--escribir] [--gate] [--json]`, with the sheet structure and P1/P2 gate matching the legacy tool.
Branch: `feat/parity-playbook`.
Test runner: Gradle + CI only.

## Specs

S1. **Sheet:** per account — personality/treatment/bible tone header, suggested pinned comment (series + next episode from `series/<cuenta>.yml`: first scriptless episode, else last EP number, else the undefined placeholder), response window, the six types (`pregunta`, `critica`, `elogio`, `pedido_mas`, `dato_dudoso`, `troll_spam`) and the golden rules. Tone/treatment come from the legacy bible when present, else personality + `voseo`.
S2. **Templates are data:** the bundled legacy voices ship as the `playbooks/templates.yml` classpath resource (verbatim legacy bodies); a payload overrides them at `fabrica-guiones/playbooks/templates.yml`. Accounts without curated templates get the undefined-template line. No account list is compiled into code.
S3. **Modes:** default prints the first account sheet plus the per-account summary (legacy dry-run); `--escribir` writes `fabrica-guiones/playbooks/<cuenta>.md`; `--json` prints the typed report. `--gate` evaluates the written sheets: `P1-sin-playbook` FAIL missing/empty, `P2-plantillas` FAIL when fewer than six `**tipo**` markers are present; exits 1 on the first finding (legacy behavior) after printing it.
S4. **Inputs:** accounts from legacy `cuentas.yml` when present, else the canonical `AccountStore`; series/bibles/templates from the payload layout. Report files under `reportes/` are not written (same convention as `board`/`status`).
S5. No regressions: full build matrix, parity and acceptance stay green.

## Tasks

| ID | Specs | Route | Status | Evidence |
|---|---|---|---|---|
| T1 | S1–S2 | inline | done | `PlaybookGenerator` + domain models + templates resource + unit tests (next-episode derivation, sheet rendering, bundled catalogue, payload override, tone fallback, gate P1/P2) |
| T2 | S3–S4 | inline | done | `playbook` command wired in `Main.kt` |
| T3 | S5 | inline | done | PR #95 squash `5edc9e9`; main CI 48889373165 success |

## Log

L1 (assistant): Ninth Phase 6 parity unit. Also lands `odd/handover-2026-12-11.md` (status note requested by the user) in this PR.
