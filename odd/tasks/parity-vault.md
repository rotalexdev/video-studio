# Parity: vault (T21) — Phase 6 tool port

Objective: port legacy `scripts/boveda.py` (validated-material vault: hook/CTA/claim pieces with reuse state, plan report and new-script reuse check) to Kotlin behind `video-studio vault [--legacy <payload>] [--plan] [--nuevo <script>] [--gate] [--json]`, including a faithful port of CPython `difflib.SequenceMatcher.ratio`.
Branch: `feat/parity-vault`.
Test runner: Gradle + CI only.

## Specs

S1. **Build:** auto pieces from official scripts (hook = first beat voice/on_text, CTA = CTA-role beat, claims = numeric voice fragments split by sentence, stable-deduplicated by normalized text), keyed by (account, type, normalized text) with every source recorded; manual entries from `boveda/manual.yml` merge sources and `allowReuse`. Output sorted by (account, type, normalized text).
S2. **Manual structure:** unparseable file → FAIL `B1-manual-parse`; non-list root → FAIL `B1-manual-lista`; per-entry non-mapping, missing cuenta/tipo/texto or invalid tipo → FAIL `B2-entrada` each. Incomplete entries are reported and skipped (the legacy crashes on them when adding — documented hardening deviation). Missing manual file is a valid auto-only vault.
S3. **Plan:** per-account sections with usage state (`REUSED` >1 auto sources, `in-use`, `manual-only`); reused pieces without reuse permission emit AVISO `B4-reutilizado`.
S4. **New-script check:** exact normalized reuse without permission → FAIL `B3-reuso-exacto`; difflib ratio ≥ 0.8 → AVISO `B6-reuso-similar`; unreadable script → FAIL `B5-lectura` (CLI). Similarity is the CPython gestalt ratio including autojunk purging for 200+ char strings, pinned against reference values computed with CPython.
S5. No regressions: full build matrix, parity and acceptance stay green.

## Tasks

| ID | Specs | Route | Status | Evidence |
|---|---|---|---|---|
| T1 | S1–S4 | inline | done | `VaultBuilder` + `DifflibRatio` + domain models + unit tests (extraction, manual B1/B2, plan B4, checkNew B3/B6, difflib reference values) |
| T2 | S3–S4 | inline | done | `vault` command wired in `Main.kt` + manual inventory entry |
| T3 | S5 | inline | done | PR #101 squash `d604de1`; main CI 48907674316 success |

## Log

L1 (assistant): Fifteenth Phase 6 parity unit. Boveda lands before adaptador (T32), which consumes its CTA items. Also closes `parity-router.md` T3 once its main CI is confirmed green.
