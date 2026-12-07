# Script lint (Phase 1, T13)

Objective: Add `script lint` to the CLI, porting the legacy `filtro_palabras.py` (T13) word filter so scripts (and optionally publish captions) are scanned against the conservative 71-term list with the same findings and severities as the legacy.
Branch: `feat/script-lint`.
Delivery strategy: `ask-on-risk`.
Test runner: Gradle `test` (JUnit 5 + `kotlin.test`) via GitHub CI only; no toolchain is installed or run on the recovery machine.

## Specs

S1. "`filtro_palabras.py` | T13 | 71-term/8-category word filter | `core/analysis/words` + `cli script lint` | 1 | Exact list." The bundled word list is the legacy `palabras_prohibidas.yml` byte-identical: 71 entries, severities `bloqueante` (42) and `suave` (29), canonical severities `blocking`/`soft`, with per-category suggested replacements and per-account single-word whitelists.
S2. Matching: legacy normalization (lowercase, NFD without combining marks, `[^a-z0-9ñ%]+` collapsed); each normalized term becomes `\bterm\b` with internal spaces as `\s+`. Scanned texts are the script topic and each beat's voice-over and on-screen text, plus `caption-*.txt` files under `<salidas>/<slug>/publish/` when `--captions <salidas-dir>` is given. Findings are deduplicated by (slug, beat, field, term) and keep the original text prefix (90 chars).
S3. Whitelist rule: a finding is skipped only when the term is a single word and appears in the script account's whitelist; multi-word phrases are never whitelisted.
S4. Golden parity: scanning the 6 official scripts with the bundled list yields 0 findings and 71 terms, matching `reportes/filtro_palabras.json` (`hallazgos: []`, `n_terminos: 71`).
S5. CLI: `script lint <path> [--words <wordlist.yml>] [--captions <salidas-dir>] [--gate] [--json]`, where `<path>` is a script file or a directory of `.yaml`/`.yml` scripts. Missing or malformed input exits `5`; `--gate` exits `1` when any `blocking` finding exists (soft findings never fail the gate). Authored artifacts and CLI output are English; finding fields are `topic`/`voice`/`on_text`/`caption`.
S6. No build runs on the recovery machine (see Engram `policy/no-installs-this-machine`); verification is GitHub CI `gradlew build` on Ubuntu and Windows for the pull request. Low-risk continuation decisions are taken without asking the user, per the 2026-12-07 instruction "Sigue, sin preguntarme las cosas que no sean tan problemáticas".

## Tasks

| ID | Spec | Route | Status | Evidence |
|---|---|---|---|---|
| T1 | S1, S2 | inline | completed | Bundled byte-identical list + `WordListLoader` + `WordFilter` (commits `7cc4479`, `f4c826a`, `4774695`, `dece48f`) |
| T2 | S3, S4 | inline | completed | Single-word whitelist + dedup + golden test (0 findings, 71 terms) |
| T3 | S5 | inline | completed | `script lint [--words] [--captions] [--gate] [--json]` CLI + README |
| T4 | S1–S6 | inline | completed | RED run `47737119033`; GREEN run `47738023233` Ubuntu+Windows at `dece48f` |

## Log

L1 (user, verbatim, 2026-12-07): "Sigue, sin preguntarme las cosas que no sean tan problemáticas" — standing instruction to continue Phase 1 units and decide low-risk matters without asking.
L2 (assistant): Read the legacy contract end to end: `scripts/filtro_palabras.py` (`buscar()`/`escanear_textos()`/`textos_guion()`/`textos_captions()`), `scripts/datos/palabras_prohibidas.yml` (71 entries counted: 42 `bloqueante`, 29 `suave`; the legacy summary line saying "8 categorías" is stale — the file has 9 category blocks), and the golden `reportes/filtro_palabras.json` (0 findings, 71 terms). PR #4 (`bible lint`) was merged to `main` (`89926a9`) under the same instruction, with main CI run `47736615212` green.
L3 (assistant): Tests-first commit observed RED in CI run `47737119033`. Three GREEN fixes in CI: `block.entradas` field name (`f4c826a`), top-level `version` field accepted (`4774695`), and non-strict decoding (`dece48f`) because four bundled entries carry unquoted commas inside flow mappings (`r: (reformular, tema sensible)`, `r: si te sirvió, guardá esto`) that the legacy YAML loader reads as an extra key with a truncated replacement — non-strict kaml ignores the extra key and yields the same truncated values, preserving parity. GREEN run `47738023233` Ubuntu+Windows. The shared legacy normalizer was extracted to `LegacyText.kt` and `BibleLinter` now uses it (existing bible tests stay green). No local build was run per `policy/no-installs-this-machine`.
