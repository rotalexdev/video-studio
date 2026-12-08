# Render manager: lock + resume (Phase 3)

Objective: Add the render-manager lock and chunk resume to `render video`: refuse to run when `render.lock` exists in the package, and with `--resume` skip chunks whose generated `Frames.kt` matches and whose PNG count is already complete.
Branch: `feat/render-resume`.
Delivery strategy: `ask-on-risk`.
Test runner: Gradle `test` (JUnit 5 + `kotlin.test`) via GitHub CI only; no toolchain is installed or run on the recovery machine.

## Specs

S1. "Resumable: if the chunk exists, has the expected count, and the hash matches, it is skipped." (§13.3) Hash here is the generated `Frames.kt` content equality (the chunk identity), checked before sources are rewritten; the frame assembler still validates counts/contiguity downstream.
S2. "`render_gestor.py` | T29b | Render manager | `render/manager` + `cli render status` | 3 | Resumable, lock." (§14) The lock is `render.lock` inside the package directory: created when a render starts, removed when it ends (success or failure), and a pre-existing lock aborts the run with `IllegalStateException` without touching it.
S3. Resume is opt-in (`render video --resume`, `RenderVideoRequest.resume`, default false); without it every chunk renders exactly as before.
S4. No build runs on the recovery machine (see Engram `policy/no-installs-this-machine`); verification is GitHub CI `gradlew build` on Ubuntu and Windows with the scripted stub runner — no real rendering. Standing instruction: "sigue y por favor no pares más a cada rato, sigue trabajando hasta terminar yoda la fase completa, no pares" (2026-12-08).

## Tasks

| ID | Spec | Route | Status | Evidence |
|---|---|---|---|---|
| T1 | S1, S4 | inline | in progress | Service tests first (resume skip, lock refuse/release); RED observed in CI |
| T2 | S1, S2 | inline | pending | Lock + resume in `RenderVideoService` |
| T3 | S3 | inline | pending | CLI `--resume` flag + README |
| T4 | S1–S4 | inline | pending | CI green Ubuntu+Windows; PR; merge on green |

## Log

L1 (user, verbatim, 2026-12-08): "Sigue y por favor no pares más a cada rato, sigue trabajando hasta terminar yoda la fase completa, no pares" — keep going until Phase 3 is complete; do not stop after each unit.
L2 (assistant): Explored first: `RenderVideoService` writes generated sources, renders every chunk, then assembles. Resume must compare the on-disk `Frames.kt` before overwriting, so the check is captured during the write phase and applied in the render loop. Lock acquisition happens before planning (after the narration check) and releases in `finally`, so failures never strand a lock we created; a foreign lock is never deleted.
