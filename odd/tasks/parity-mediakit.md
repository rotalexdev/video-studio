# Parity: mediakit (T38) — Phase 6 tool port

Objective: port legacy `scripts/mediakit.py` (one-page media-kit PDF per account, regenerated from disk) to Kotlin behind `video-studio mediakit [--legacy <payload>] [--cuenta <id>] [--gate] [--json]`, with the M1 gate and page sections matching the legacy tool.
Branch: `feat/parity-mediakit`.
Test runner: Gradle + CI only.

## Specs

S1. **Page:** A4, top accent band with handle/platforms/tone, bio + offer, color chips (primary/surface/primary-container from the dark-preferred color-pack), treatment + anchor vocabulary (first 6 preferred), active series (premise + episodes with published/in-production state), metrics aggregate or the legacy no-data line, and publication conditions (base time, stagger, hashtag count, format lines).
S2. **Gate:** accounts without a `bio_por_cuenta` block fail `M1-sin-bio` and produce no page; `--gate` exits 1 on findings. `--cuenta` limits generation to one account.
S3. **Determinism:** the PDF is written by a minimal in-tree writer (fixed object order, no dates, uncompressed stream): identical inputs produce identical bytes (test-asserted). Deviations from reportlab: Helvetica base fonts with WinAnsi encoding instead of embedded DejaVu (glyphs outside WinAnsi degrade to `?`), and no unix external attributes.
S4. No regressions: full build matrix, parity and acceptance stay green.

## Tasks

| ID | Specs | Route | Status | Evidence |
|---|---|---|---|---|
| T1 | S1–S3 | inline | done | `MediaKitGenerator` + `SimplePdf` + domain models + unit tests (byte determinism, sections, graceful empties, wrap, tokens dark-preference, metrics aggregation, PDF escaping) |
| T2 | S2 | inline | done | `mediakit` command wired in `Main.kt` + manual inventory entry |
| T3 | S4 | inline | done | PR #109 squash `09e19a2`; main CI 48924881087 success |

## Log

L1 (assistant): Twenty-third Phase 6 parity unit. Also closes `parity-dubbuild.md` T3 (PR #106; main CI 48917221127 success).
