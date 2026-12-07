# Pipeline dry-run (Phase 1)

Objective: Add `pipeline` with `--dry-run` planning to the CLI, porting the legacy `pipeline.py` stage DAG so the Phase 1 plan (order, tools, availability) is inspectable before any execution engine exists.
Branch: `feat/pipeline-dry-run`.
Delivery strategy: `ask-on-risk`.
Test runner: Gradle `test` (JUnit 5 + `kotlin.test`) via GitHub CI only; no toolchain is installed or run on the recovery machine.

## Specs

S1. "Delivery: domain, account store, data, YAML/JSON, account CRUD/validate/import/export, legacy import, bibles, series, `script validate`, `board`, `status`, `pipeline --dry-run`, `doctor` D1–D8." The pipeline plan is the legacy DAG in canonical stage order: PRE-RENDER (`filtro_palabras` T13, `biblia_estilo` T14, `anticolision` T15, `boveda` T21, `series_plan` T16, `pacing` T39), DAILY (`calendario` T23, `qa_audio` T28, `retencion` T27, `doctor` T34, `render_gestor` T29b, `tablero` T22, `tanda_status`), WEEKLY (`radar_temas` T11, `verifica_datos` T12, `enrutador` T33, `optimizador` T35, `dub_planner` T36, `fatiga_formato` T43, `campanas` T42, `fuentes_vivas` T40, `handles` T41). The executable legacy `pipeline.py` lists are the contract (PLAN §16.1 abbreviates WEEKLY to 6).
S2. Each step carries its stage, legacy tool name, task id (`T13`…; `tanda_status` has none in the legacy), an English label, and availability in this codebase today: `filtro_palabras` (`script lint`), `biblia_estilo` (`bible lint`), `doctor` (`doctor --legacy`), `tablero` (`board`), and `tanda_status` (`status`) are available; every other step is planned, never silently dropped.
S3. CLI: `pipeline [--dry-run] [--legacy <dir>] [--json]` plans PRE-RENDER + DAILY (the legacy default mode); subcommands `pipeline pre-render|daily|weekly|all --dry-run` plan a single stage or all three. Stage selection is canonicalized to pre-run order regardless of invocation.
S4. "`pipeline` with zero accounts fails with a clear configuration error and a hint to `account add` or `account import`." Account count comes from the `--legacy` payload `cuentas.yml` when given, else the workspace account store; zero accounts exit `5` (after printing the JSON report in `--json` mode). Execution without `--dry-run` is not available in Phase 1: it exits `5` naming the individually available tools. Full execution is Phase 6.
S5. No build runs on the recovery machine (see Engram `policy/no-installs-this-machine`); verification is GitHub CI `gradlew build` on Ubuntu and Windows. Low-risk continuation decisions are taken without asking, per "Sigue, sin preguntarme las cosas que no sean tan problemáticas" (2026-12-07).

## Tasks

| ID | Spec | Route | Status | Evidence |
|---|---|---|---|---|
| T1 | S1, S2 | inline | completed | `PipelinePlanner` DAG + availability in `core/engine` (commit `e6f34ee`) |
| T2 | S3, S4 | inline | completed | `pipeline` CLI (default pre-render+daily, stage subcommands, zero-account gate) + README (commit `e6f34ee`) |
| T3 | S1–S5 | inline | completed | RED run `47759848872`; GREEN run `47760085545` Ubuntu+Windows at `e6f34ee` |

## Log

L1 (user, verbatim, 2026-12-07): "Segui" — continue with the last Phase 1 unit under the standing instruction "Sigue, sin preguntarme las cosas que no sean tan problemáticas".
L2 (assistant): Read the legacy contract end to end: `scripts/pipeline.py` (136 lines; PRE_RENDER 6 / DAILY 7 / WEEKLY 9 steps, each run with `--gate`, default mode pre-render+daily, exit 1 iff any step failed) and PLAN §16.1 (same DAG, WEEKLY abbreviated to 6). The executable legacy lists win. Phase 1 already ports filtro (script lint), biblia (bible lint), doctor (--legacy), tablero (board), and tanda_status (status), which the plan marks available; execution orchestration stays Phase 6, so this unit ships the dry-run plan plus the zero-account gate.
L3 (assistant): Tests-first commit observed RED in CI run `47759848872` (unresolved `PipelinePlanner`). Implementation in `e6f34ee`; GREEN: CI run `47760085545`, `gradlew build` success on Ubuntu and Windows. CLI options are declared per concrete command (repo pattern) instead of inherited delegates, since no local run can verify Clikt inheritance on the recovery machine. With this merge, Phase 1 delivery is complete: scaffold, accounts, legacy import, `init`, `script validate`, `script lint`, `bible lint`, `doctor` D1–D8, `board`, `status`, and `pipeline --dry-run`. No local build was run per `policy/no-installs-this-machine`.
