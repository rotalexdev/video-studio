# Doctor references D1-D8 (Phase 1)

Objective: Extend `doctor` with the legacy T34 cross-reference checks D1–D8 so a legacy payload can be validated as one structural gate, while the Phase 0 `doctor` output without `--legacy` stays unchanged.
Branch: `feat/doctor-references`.
Delivery strategy: `ask-on-risk`.
Test runner: Gradle `test` (JUnit 5 + `kotlin.test`) via GitHub CI only; no toolchain is installed or run on the recovery machine.

## Specs

S1. "`doctor` reproduces D1–D8." With `--legacy <fabrica-guiones-dir>`, `doctor` validates: D1 series episode `guion_slug` exists in `guiones/`; D2 series `cuenta` exists in `cuentas.yml`; D3 `boveda/manual.yml` items have valid cuenta and tipo (`hook`/`cta`/`claim`/`frase`); D4 every cuenta has complete `bio_por_cuenta` (handle/bio/oferta) and `bio/<id>.html`; D5 every `guiones-dub/*.yaml` has a live origin script; D6 every `metricas/metricas.csv` slug exists as script or package; D7 every `reportes/calendario.json` plan slug and carpeta exists; D8 every `salidas/*/manifest.json` `guion.file` exists in `guiones/`.
S2. Finding rules keep the legacy ids (`D1-ep-slug`, `D2-serie-cuenta`, `D2-serie-parse`, `D3-manual-cuenta`, `D3-manual-tipo`, `D3-manual-parse`, `D3-manual-estructura`, `D4-bio-falta`, `D4-bio-campo`, `D4-bio-html`, `D5-dub-huerfano`, `D6-metricas-slug`, `D7-calendario-slug`, `D7-calendario-paquete`, `D7-calendario-parse`, `D8-manifest-guion`, `D8-manifest-parse`); details are English. Optional inputs (manual, metricas, calendario, dubs, salidas) are skipped when absent, as in the legacy.
S3. Golden parity: the recovered payload (6 scripts, 3 cuentas, complete bios, valid manual/metrics/calendar/manifests/dub) yields 0 findings with `scripts=6`, `accounts=3`, matching `reportes/doctor.json` (`guiones: 6`, `cuentas: 3`, `checks: 8`, `fails: 0`, `hallazgos: []`).
S4. CLI: `doctor [--json] [--gate] [--legacy <dir>]`. Without `--legacy`, the Phase 0 report and output are unchanged. A missing payload or `cuentas.yml` exits `5`; `--gate` exits `1` when any reference finding exists. `--json` adds `referenceFindings`, `legacyScripts`, and `legacyAccounts` fields.
S5. No build runs on the recovery machine (see Engram `policy/no-installs-this-machine`); verification is GitHub CI `gradlew build` on Ubuntu and Windows. Low-risk continuation decisions are taken without asking, per "Sigue, sin preguntarme las cosas que no sean tan problemáticas" (2026-12-07).

## Tasks

| ID | Spec | Route | Status | Evidence |
|---|---|---|---|---|
| T1 | S1, S2 | inline | pending | `ReferenceDoctor` in `core/engine` |
| T2 | S3 | inline | pending | Golden + per-rule tests |
| T3 | S4 | inline | pending | `doctor --legacy/--gate` CLI + README |
| T4 | S1–S5 | inline | pending | CI green; merge on green |

## Log

L1 (user, verbatim, 2026-12-07): "Sigue, sin preguntarme las cosas que no sean tan problemáticas" — standing instruction to continue Phase 1 units and decide low-risk matters without asking. PR #5 (`script lint`) was merged to `main` (`e71eae7`) under it, with main CI run `47739134381` green.
L2 (assistant): Read the legacy contract end to end: `scripts/doctor.py` (D1–D8, findings `sev/regla/detalle`), the golden `reportes/doctor.json`/`doctor.md` (6 scripts, 3 cuentas, 0 fails), and the payload structures each check reads (`series/*.yml`, `boveda/manual.yml`, `bio_por_cuenta` + `bio/*.html`, `guiones-dub/`, `metricas/metricas.csv`, `reportes/calendario.json`, `salidas/*/manifest.json`). The existing Phase 0 `doctor` (java/workspace/accounts checks) is preserved when `--legacy` is absent.
