# Status (Phase 1, T22 companion)

Objective: Add `status` to the CLI, porting the legacy `tanda_status.py` so every script is classified against its package manifest (`salidas/<slug>/manifest.json`) by slug or by SHA-256, with pending scripts and orphan packages reported.
Branch: `feat/status`.
Delivery strategy: `ask-on-risk`.
Test runner: Gradle `test` (JUnit 5 + `kotlin.test`) via GitHub CI only; no toolchain is installed or run on the recovery machine.

## Specs

S1. "`tanda_status.py` | — | Tanda status | `core/engine/status` + `cli status` | 1 | Summary." For each `guiones/guion*.yaml` (sorted), compute the file SHA-256 and compare with `salidas/*/manifest.json` keyed by folder name: direct slug match with equal SHA is up to date (with `timeline` dur/frames/fps detail when present); no slug folder falls back to a SHA match in any manifest (historical slug); a slug folder with a different SHA is pending stale; no match at all is pending without package.
S2. Orphan manifests whose `guion.sha256` matches no current script produce a warning each (unreadable manifests are skipped, as in the legacy `_error` handling); a manifest folder matching the script slug but unreadable counts as stale with empty manifest SHA, as in the legacy.
S3. Golden parity on the recovered payload shape: all 6 scripts up to date — five by historical SHA (`concept-drop`, `method-steps`, `myth-tear`, `objection-chat`, `story-turn` folders) and `stat-rush-feroz` by direct slug with detail `sha match, dur=34.3s frames=1030 @30fps`; 0 pending, 0 orphan warnings.
S4. CLI: `status [--legacy <dir>] [--json]`. The payload defaults to the workspace root. Exit code is `1` when any script is pending (legacy `sys.exit(0 if not pendientes else 1)`), in both human and JSON modes; otherwise `0`. Human and JSON details are English; the classification is the legacy one.
S5. No build runs on the recovery machine (see Engram `policy/no-installs-this-machine`); verification is GitHub CI `gradlew build` on Ubuntu and Windows. Low-risk continuation decisions are taken without asking, per "Sigue, sin preguntarme las cosas que no sean tan problemáticas" (2026-12-07).

## Tasks

| ID | Spec | Route | Status | Evidence |
|---|---|---|---|---|
| T1 | S1, S2 | inline | completed | `TandaStatusChecker` in `core/engine` (commit `76583d1`) |
| T2 | S3 | inline | completed | Golden (6 up to date, 0 pending/warnings) + classification tests |
| T3 | S4 | inline | completed | `status [--legacy] [--json]` CLI + README (commit `76583d1`) |
| T4 | S1–S5 | inline | completed | RED run `47752399109`; GREEN run `47752623984` Ubuntu+Windows at `76583d1` |

## Log

L1 (user, verbatim, 2026-12-07): "Bueno" — acknowledgement to continue Phase 1 under the standing instruction "Sigue, sin preguntarme las cosas que no sean tan problemáticas". PR #7 (`board`) was merged to `main` (`629d021`) under it, with main CI run `47751976346` green.
L2 (assistant): Read the legacy contract end to end: `tanda_status.py` (76 lines, no report file — printed summary, exit 1 iff pendientes), and verified the recovered manifests: every `salidas/*/manifest.json` `guion.sha256` equals the SHA-256 of its script file, five folders are historical theme-only names (SHA fallback path) and `stat-rush-feroz` matches by slug with timeline `{duracion_s: 34.333…, frames: 1030, fps: 30}`. Remaining Phase 1 work after this unit: `pipeline --dry-run`.
L3 (assistant): Tests-first commit observed RED in CI run `47752399109` (unresolved `TandaStatusChecker`). Implementation in `76583d1`; GREEN: CI run `47752623984`, `gradlew build` success on Ubuntu and Windows. The golden test writes manifests with the real SHA-256 of each copied official script (five historical folders via SHA fallback, `stat-rush-feroz` by slug with timeline detail) and reproduces 6 up to date / 0 pending / 0 warnings. Classification details are English; unreadable slug manifests count as stale with empty manifest SHA, as in the legacy. No local build was run per `policy/no-installs-this-machine`.
