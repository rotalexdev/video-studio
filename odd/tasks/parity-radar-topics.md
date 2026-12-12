# Parity: radar topics (T11) — Phase 6 tool port

Objective: port legacy `scripts/radar_temas.py` (topic radar: editable queries, hook-heuristic ranking, dedupe and raw briefs per account) to Kotlin behind `video-studio radar topics [--legacy <payload>] [--sin-briefs] [--regenerar] [--gate] [--json]`.
Branch: `feat/parity-radar-topics`.
Test runner: Gradle + CI only (search is injected; tests never touch the network).

## Specs

S1. **Ranking:** per-result heuristic score identical to the legacy (digit +3, question +2, hook word +2, study word +2, `2026` +1, long-title and reddit penalties −2). Dedupe drops later ideas whose title Jaccard (content tokens) > 0.7 or difflib ratio > 0.85 against any kept title; results sorted by descending score (stable).
S2. **Briefs:** top 2 ideas per queried account get a raw brief with the account's declared format skeleton (legacy editorial map, verbatim beat skeletons), cleaned title angle, a numbered-sentence hook from the snippet when present, a domain-pattern hook when a clean 2–4 word domain exists, and the source URL. Accounts without declared formats get ranking only.
S3. **Snapshot:** writes `<date>_radar.md` + `<date>_resultados.json` (top 60 ideas) under `fabrica-guiones/radar/`; `--regenerar` rebuilds today's report from the cached snapshot without searching; `--sin-briefs` skips brief sections. Gate: 0 searches (live mode) exits 1; 0 ideas is OK (quiet niche).
S4. No regressions: full build matrix, parity and acceptance stay green.

## Tasks

| ID | Specs | Route | Status | Evidence |
|---|---|---|---|---|
| T1 | S1–S2 | inline | done | `TopicRadar` + domain models + unit tests (scoring signals/penalties, dedupe Jaccard/difflib, title/domain/hook extraction, brief rendering, report shape) |
| T2 | S3 | inline | done | `radar topics` command wired in `Main.kt` + manual inventory entry (M1-exempt discovery reporter) |
| T3 | S4 | inline | done | PR #112 squash `ade38ca`; main CI 48952084100 success |

## Log

L1 (assistant): Twenty-sixth Phase 6 parity unit — the last PLAN §16.2 tool before the smoke-test ports. Also closes `parity-mediakit.md` T3 (PR #109; main CI 48924881087 success).
