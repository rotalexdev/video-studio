# Bible lint (Phase 1)

Objective: Add `bible lint` to the CLI, porting the legacy `biblia_estilo.py` (T14) linter so every official script is checked against its account bible with the same check ids and outcomes as the legacy report.
Branch: `feat/bible-lint`.
Delivery strategy: `ask-on-risk`.
Test runner: Gradle `test` (JUnit 5 + `kotlin.test`) via GitHub CI only; no toolchain is installed or run on the recovery machine.

## Specs

S1. "`biblia_estilo.py` | T14 | Bible/style lint | `core/analysis/bible` + `cli bible lint` | 1 | `max_palabras`, vocab, CTA." Each script is linted against the bible of its own account with the legacy check ids, in order: `hook_sin_saludo`, `frases_prohibidas`, `vocab_evitado`, `tuteo`, `frase_larga`, `promedio_alto`, `cta_debil`, `dato_sin_numero`, `numero_sin_origen` (plus `beats` when the script has none).
S2. Golden parity: the 6 official scripts against the 3 imported legacy bibles reproduce `reportes/biblia_estilo.json` — 54/54 checks OK, 0 failures, and the same `promedio_alto` averages (concept-drop 6.6, method-steps 6.1, myth-tear 9.3, objection-chat 8.4, stat-rush 10.1, story-turn 7.7).
S3. Matching runs on legacy-normalized text: lowercase, NFD without combining marks, `[^a-z0-9ñ%]+` collapsed to single spaces. Bible patterns are normalized the same way; sentence splitting for length checks uses the legacy `[.!?:]+` split over the beat voice-over.
S4. The bible is the canonical `StyleBible` of the script's account from the workspace account store (`treatment`, `maxWords`, `averageMax`, `avoidedVocab`, `forbiddenPhrases`, `ctaPatterns`, `numbersRequireData`, `requireNumberSource`). A script whose account is not in the store reports a single failing `account` check. `--account <id>` restricts the run to that account's scripts.
S5. CLI: `bible lint <path> [--account <id>] [--gate] [--json]`, where `<path>` is a script file or a directory of `.yaml`/`.yml` scripts. Missing or malformed input exits `5`; `--gate` exits `1` when any check fails. Authored artifacts and CLI output are English; check ids stay the legacy machine ids.
S6. No build runs on the recovery machine (see Engram `policy/no-installs-this-machine`); verification is GitHub CI `gradlew build` on Ubuntu and Windows for the pull request.

## Tasks

| ID | Spec | Route | Status | Evidence |
|---|---|---|---|---|
| T1 | S1–S3 | inline | pending | `BibleLinter` port in `core/engine` |
| T2 | S4 | inline | pending | Domain reports + `BibleLintService` over `AccountStore` |
| T3 | S5 | inline | pending | `bible lint` CLI + README |
| T4 | S1–S6 | inline | pending | Unit tests + golden integration; CI green |

## Log

L1 (user, verbatim, 2026-12-07): "Si y luego sigue" — approves merging PR #3 (`script validate`) and continuing with the next Phase 1 unit. This document covers `bible lint` (T14); remaining Phase 1 items are `board`, `status`, `pipeline --dry-run`, `doctor` D1–D8, and `script lint` (T13).
L2 (assistant): Read the legacy contract end to end: `scripts/biblia_estilo.py` `check_guion()` (9 checks), `scripts/matriz_lib.py` `normalizar()` (lowercase + NFD strip marks + `[^a-z0-9ñ%]+` collapse), and the golden `reportes/biblia_estilo.json` (6 scripts × 9 checks, all OK). The canonical `StyleBible` already carries every field the linter consumes via the legacy importer.
