# Render palette embedding (Phase 3)

Objective: Embed the per-account dark-scheme palette roles into generated chunk scenes so `SceneRenderer` draws each account's cards in its own theme instead of the default palette.
Branch: `feat/render-palette`.
Delivery strategy: `ask-on-risk`.
Test runner: Gradle `test` (JUnit 5 + `kotlin.test`) via GitHub CI only; no toolchain is installed or run on the recovery machine.

## Specs

S1. "A `Scene` embedded as Kotlin data (cues, theme, account, assets) to avoid I/O at render time." (§13.4) Today the generated scene carries only `themeAccount` by name and the renderer falls back to `CardPalette.Default`; this unit embeds the six dark palette roles in the scene data itself.
S2. "Show a bundled per-account M3 theme pack (36 roles per scheme)" exists (`render theme`). The palette subset is `surface`, `on-surface`, `on-surface-variant`, `primary`, `on-primary`, `surface-container-high` from the dark scheme — the same roles `CardPalette.from(ThemeTokens)` already maps.
S3. Unknown roles are dropped at generation; missing roles fall back per-role to the default palette at render time. Generation stays deterministic (canonical role order).
S4. No build runs on the recovery machine (see Engram `policy/no-installs-this-machine`); verification is GitHub CI `gradlew build` on Ubuntu and Windows. Standing instruction: "sigue" (2026-12-08).

## Tasks

| ID | Spec | Route | Status | Evidence |
|---|---|---|---|---|
| T1 | S1, S4 | inline | in progress | Generator + palette tests first; RED observed in CI |
| T2 | S1, S3 | inline | pending | Domain `Scene.themeRoles`, `FramesGenerator` emission, `CardPalette.fromRoles`, renderer derivation |
| T3 | S2 | inline | pending | `RenderVideoService` + `render frames` load bundled roles |
| T4 | S1–S4 | inline | pending | CI green Ubuntu+Windows; PR; merge on green |

## Log

L1 (user, verbatim, 2026-12-08): "sigue" — continue Phase 3 with the next gap (per-account palette in generated scenes).
L2 (assistant): Explored first: bundled packs load through `ThemeTokensLoader` (3 legacy accounts); `RenderVideoServiceTest` already uses a bundled account, so loading roles inside the service keeps those tests green. Domain `Scene` gains `themeRoles` with an empty default, so existing constructions and JSON stay compatible; the generated call to `SceneRenderer.render` is unchanged because the renderer derives the palette from the scene when no explicit palette is passed.
