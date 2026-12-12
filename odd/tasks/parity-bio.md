# Parity: bio (T25) — Phase 6 tool port

Objective: port legacy `scripts/link_bio.py` (self-contained link-in-bio HTML page per account) to Kotlin behind `video-studio bio [--legacy <payload>] [--gate] [--json]`, with B1/B2/B3 findings and page structure matching the legacy tool.
Branch: `feat/parity-bio`.
Test runner: Gradle + CI only.

## Specs

S1. **Findings:** account without a `bio_por_cuenta` block → FAIL `B1-bio-block`; missing/blank handle, bio or offer → FAIL `B2-bio-campo` each; generated HTML without the account seed → FAIL `B3-seed`. Accounts with incomplete blocks are reported and skipped (the legacy crashes building their page — documented hardening deviation).
S2. **Page:** one self-contained HTML file (zero JS, zero external assets) with the seed color, avatar initial, handle, bio, offer CTA, series episodes (sha-current packages marked `package ready`, scripted-but-unpackaged `in production`), platform links from the planned handle and cross-links to the other network accounts with pages. Operator data is HTML-escaped (legacy interpolates raw — documented hardening deviation); frame labels are English, operator content verbatim.
S3. **Outputs:** pages written to `fabrica-guiones/bio/<cuenta>.html` plus a copy at `download/bio-<cuenta>.html` under the payload (legacy copies to a hard-coded home path). `--gate` exits 1 on FAIL findings.
S4. No regressions: full build matrix, parity and acceptance stay green.

## Tasks

| ID | Specs | Route | Status | Evidence |
|---|---|---|---|---|
| T1 | S1–S2 | inline | done | `BioPageGenerator` + domain models + unit tests (findings, HTML rendering/escaping, episode freshness, legacy bio parsing) |
| T2 | S3 | inline | done | `bio` command wired in `Main.kt` + manual inventory entry |
| T3 | S4 | inline | done | PR #103 squash `04dccf0`; main CI 48911534165 success |

## Log

L1 (assistant): Seventeenth Phase 6 parity unit.
