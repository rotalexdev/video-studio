# Parity: render gestor (T29b) — Phase 6 tool port

Objective: port legacy `scripts/render_gestor.py` (per-package render currency states against manifest timeline) to Kotlin behind `video-studio render gestor [--legacy <payload>] [--pkg <slug>] [--gate] [--json]`.
Branch: `feat/parity-render-gestor`.
Test runner: Gradle + CI only.

## Specs

S1. **States:** `CURRENT` only when the QA report passes, rendered frames equal the manifest timeline frames (explicit `timeline.frames` or the `per_beat` sum) and the script sha256 is still current; `STALE` on frame mismatch or outdated script; `NO_RENDER` without mp4/report; `BROKEN` for mp4 without report, unreadable report, failed QA items, or report without mp4.
S2. **Report shapes:** both the legacy farmrender report (`qa` items, `frames_rendered`) and this project's render report (`items`, `frames`) are read.
S3. **Findings/gate:** BROKEN → FAIL `G1-render-roto`, STALE → AVISO `G2-render-stale`, NO_RENDER → AVISO `G3-sin-render`; `--gate` exits 1 on FAILs. Packages with unreadable manifests are skipped (legacy `paquetes()` tolerance).
S4. No regressions: full build matrix, parity and acceptance stay green.

## Tasks

| ID | Specs | Route | Status | Evidence |
|---|---|---|---|---|
| T1 | S1–S3 | inline | done | `RenderGestorChecker` + domain models + unit tests (all five states, both report shapes, pkg filter) |
| T2 | S3 | inline | done | `render gestor` command wired in `Main.kt` + manual inventory entry |
| T3 | S4 | inline | pending | CI green on PR; merge on green; main CI verified |

## Log

L1 (assistant): Twenty-ninth Phase 6 parity unit — the T29b half of the render manager, needed by the pipeline runner.
