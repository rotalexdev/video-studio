# Pipeline runner: real execution of the stage DAG (Phase 6 close-out)

Objective: turn `pipeline` from dry-run-only into real in-process execution of the 22-step DAG (pre-render 6, daily 7, weekly 9) through the same engine services as the individual commands, with PLAN §16.1 semantics: `--strict` stop-on-first-failure, `--resume` skip previously passed steps, `--silent` cron mode, and `--gate` exit semantics so `pipeline daily --gate` reproduces the board verdict.
Branch: `feat/pipeline-runner`.
Test runner: Gradle + CI only.

## Specs

S1. **Runner (engine):** canonical stage order regardless of selection order; per-step outcome PASSED/FAILED/SKIPPED with duration measured by an injected clock; exceptions inside a step become FAILED with the exception message; missing executors stay SKIPPED with an explicit detail (never silently dropped).
S2. **Strict/resume:** `--strict` skips every step after the first failure; `--resume` reads `reportes/pipeline.json` from the previous run and skips tools that passed. Every execution writes that report file (including `--json` runs).
S3. **Wiring:** each step calls the same engine entry point as its standalone command with the same payload conventions (notably qa_audio/doctor/board/tanda keep their existing `legacy ?: workspace` payload shapes). Weekly network steps genuinely search/probe when selected.
S4. **Plan stays:** `--dry-run` prints the planner report (now all 22 steps available); zero accounts exits 5 with the hint in both modes, exactly as before.
S5. No regressions: full build matrix, parity and acceptance stay green.

## Tasks

| ID | Specs | Route | Status | Evidence |
|---|---|---|---|---|
| T1 | S1–S2 | inline | done | `PipelineRunner` + domain run report + planner availability flipped (22/22) + unit tests (order, strict, resume, missing executor, exception-to-failure, weekly) |
| T2 | S3–S4 | inline | done | `PipelineCommands` rewritten: execution default, dry-run plan, strict/resume/silent/gate/json flags, report persistence |
| T3 | S5 | inline | done | PR #117 squash `07c4ea5`; main CI 48970498866 success |

## Log

L1 (assistant): Thirtieth Phase 6 unit — the pipeline execution that closes the §16.1 acceptance story together with the T15/T29b ports it depends on. Also closes `parity-livesources.md` T3 (PR #111; main CI 48950194613 success).
