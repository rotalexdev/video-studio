# Board (Phase 1, T22)

Objective: Add `board` to the CLI, porting the legacy `tablero.py` (T22) 9-block board so it aggregates the same signals from disk with the same counts as the legacy report.
Branch: `feat/board`.
Delivery strategy: `ask-on-risk`.
Test runner: Gradle `test` (JUnit 5 + `kotlin.test`) via GitHub CI only; no toolchain is installed or run on the recovery machine.

## Specs

S1. "`tablero.py` | T22 | 9-block board | `core/board` + `cli board` | 1/6 | `--gate`." The board aggregates, from disk only: (1) matrix — cuentas, guiones, paquetes vigentes por sha256 de archivo, dubs; (2) series — estado de cada EP derivado del disco (`publ`/`paq`/`guion`/`brief`); (3) datos — claims por estado desde `reportes/verificacion-*.json`; (4) bóveda — piezas/reutilizadas desde `reportes/boveda.json`; (5) radar — última instantánea `*_resultados.json`; (6) protección — FAILs abiertos de anticolisión/biblia_estilo/filtro_palabras/boveda con sus estructuras reales por reporte; (7) producción — cobertura b-roll (`pendientes` passthrough) y huella de voz; (8) publicación — filas de `metricas.csv`; (9) capa T26–T45 — conteo de FAILs de los 20 reportes con envelope común.
S2. "`board --json` matches (normalized) `reportes/tablero.json`." Golden parity on the recovered payload shape: matrix 3 cuentas / 6 guiones / 6 vigentes / 0 sin_paquete; series estoico_diario, mentalidad_feroz y riqueza_mental con eps `[paq, paq, brief]`; datos `{SIN FUENTE: 3, INTERNA: 1, DUDOSA: 2}`; bóveda `{piezas: 21, reutilizadas: 1}`; radar snapshot `2026-11-22_resultados.json` con 60 ideas; protección y nuevos en 0; `metricas_filas: 0`; hallazgos vacíos. The legacy `generado` date is omitted (deterministic artifacts carry no hidden dates).
S3. Open FAILs from protection (rule `T-abierto-<tool>`), voice print (`T-abierto-voz_huella`) and the T26–T45 layer (`T-nuevo-<tool>`) become board findings (detail truncated to 160 chars), counted once each in `hallazgos`; `fails_abiertos` in datos is the per-tool summary. The legacy `bloque_produccion` bug (voice-print findings appended to an undefined `hall`) is fixed by passing the findings list through, matching the documented intent.
S4. CLI: `board [--legacy <dir>] [--gate] [--json]`. The payload defaults to the workspace root; `--legacy` points at a `fabrica-guiones` directory for the Phase 1 parity run. Missing reports/subdirs degrade to the legacy "sin reporte" state (counts 0 / absent blocks), never to invented data. `--gate` exits `1` when open FAIL findings exist. Output and JSON keys are English; finding rules keep legacy ids.
S5. No build runs on the recovery machine (see Engram `policy/no-installs-this-machine`); verification is GitHub CI `gradlew build` on Ubuntu and Windows. Low-risk continuation decisions are taken without asking, per "Sigue, sin preguntarme las cosas que no sean tan problemáticas" (2026-12-07).

## Tasks

| ID | Spec | Route | Status | Evidence |
|---|---|---|---|---|
| T1 | S1, S2 | inline | completed | `BoardBuilder` 9 blocks in `core/engine` (commit `4bf481f`) |
| T2 | S3 | inline | completed | Open-fail findings + golden parity test (matrix 3/6/6, series paq/paq/brief ×3, datos 3/1/2, bóveda 21/1, radar 60 ideas, 0 findings) |
| T3 | S4 | inline | completed | `board [--legacy] [--gate] [--json]` CLI + README (commit `4bf481f`) |
| T4 | S1–S5 | inline | completed | RED run `47751013694`; GREEN run `47751317442` Ubuntu+Windows at `4bf481f` |

## Log

L1 (user, verbatim, 2026-12-07): "Bueno" — acknowledgement to continue Phase 1 under the standing instruction "Sigue, sin preguntarme las cosas que no sean tan problemáticas". This unit is `board` (T22); remaining Phase 1 work after it is `status` and `pipeline --dry-run`.
L2 (assistant): Read the legacy contract end to end: `scripts/tablero.py` (349 lines, 9 blocks, per-report fail extraction in `fails_de()`), the golden `reportes/tablero.json`/`tablero.md` (0 findings; matrix 3/6/6; series paq/paq/brief ×3; datos SIN FUENTE 3/INTERNA 1/DUDOSA 2; bóveda 21/1; radar 60 ideas; métricas 0), and `series/*.yml` episode shape (`guion_slug`, optional `publicado`). Noted the legacy `bloque_produccion` calls without the findings list (latent NameError when voice-print fails exist); the port passes findings correctly.
L3 (assistant): Tests-first commit observed RED in CI run `47751013694` (unresolved `BoardBuilder`). Implementation in `4bf481f`; GREEN: CI run `47751317442`, `gradlew build` success on Ubuntu and Windows. The golden test assembles the recovered payload shape from byte-identical fixtures (cuentas/series/scripts), writes per-script manifests with the real SHA-256 of each script file, and reproduces the golden counts exactly, with `brollWithoutCue` passed through from the b-roll report. `core/domain` gained the `kotlinx-serialization-json` dependency for the passthrough element. No local build was run per `policy/no-installs-this-machine`.
