# Parity: manual (T44) — Phase 6 tool port

Objective: port legacy `scripts/manual_op.py` (self-regenerating operations manual) to Kotlin behind `video-studio manual [--write] [--gate] [--json]`, generating the manual from the live Clikt command tree and the real pipeline planner order instead of Python sources.
Branch: `feat/parity-manual`.
Test runner: Gradle + CI only.

## Specs

S1. **Inventory from the tree:** leaf names and long flags come from Clikt registration (`registeredSubcommands`/`registeredOptions`) walked from the same `videoStudioRoot()` the CLI executes; summaries and capability ids (T-NN from PLAN §16.2) are the curated documentation layer. The dual `pipeline` command (runnable root and group) appears as its own leaf.
S2. **House rules:** `M1-sin-gate` FAIL for decision tools without `--gate` (infrastructure/reporting/interactive commands exempt with explicit reasons in `ManualGenerator.NO_GATE_OK`, including group prefixes such as `remote`/`job`); `M2-sin-docstring` FAIL for tools without a summary. A CLI test pinches the real inventory against M1/M2 so drift fails CI.
S3. **Manual sections:** session protocol, pipeline order read from `PipelinePlanner` (pre-render/daily/weekly steps), recommended cron line, and one section per tool sorted by capability id (blank last) then name, with usage and non-gate flags. `--write` persists to `fabrica-guiones/manual/OPERACION.md`; `--json` prints the typed report; `--gate` exits 1 on FAIL findings.
S4. No regressions: full build matrix, parity and acceptance stay green.

## Tasks

| ID | Specs | Route | Status | Evidence |
|---|---|---|---|---|
| T1 | S1–S2 | inline | done | `ManualGenerator` + domain models + `ManualInventory` tree walk + unit/inventory tests |
| T2 | S3 | inline | done | `manual` command wired in `Main.kt` (tree extracted to `videoStudioRoot()`) |
| T3 | S4 | inline | done | PR #97 squash `e8ed511`; main CI 48895836338 success |

## Log

L1 (assistant): Eleventh Phase 6 parity unit (WEEKLY stage). Also closes `parity-playbook.md` T3 once its main CI is confirmed.
