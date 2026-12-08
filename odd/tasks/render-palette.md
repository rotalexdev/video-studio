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
| T1 | S1, S4 | inline | completed | RED run `47987550016` (unresolved `themeRoles`/`fromRoles`) |
| T2 | S1, S3 | inline | completed | Domain `Scene.themeRoles`, `FramesGenerator` emission, `CardPalette.fromRoles`, renderer derivation (commit `a9c8e23`) |
| T3 | S2 | inline | completed | `RenderVideoService` + `render frames` load bundled roles via `ThemeTokensLoader.paletteRoles` (commit `a9c8e23`) |
| T4 | S1–S4 | inline | completed | GREEN run `47987833644` Ubuntu+Windows first try at `a9c8e23` |

## Log

L1 (user, verbatim, 2026-12-08): "sigue" — continue Phase 3 with the next gap (per-account palette in generated scenes).
L2 (assistant): Explored first: bundled packs load through `ThemeTokensLoader` (3 legacy accounts); `RenderVideoServiceTest` already uses a bundled account, so loading roles inside the service keeps those tests green. Domain `Scene` gains `themeRoles` with an empty default, so existing constructions and JSON stay compatible; the generated call to `SceneRenderer.render` is unchanged because the renderer derives the palette from the scene when no explicit palette is passed.
L3 (assistant): Tests-first commit observed RED in CI run `47987550016` (unresolved `themeRoles`/`fromRoles`). Implementation in `a9c8e23`: `Scene.themeRoles` (empty default), generator emits the six-role subset in canonical order with literals escaped and unknown roles dropped, `CardPalette.fromRoles` (per-role fallback; `from(ThemeTokens)` now delegates), `SceneRenderer` derives the palette from the scene, and both `RenderVideoService` and `render frames` load the bundled dark roles (unknown account → exit `5` in CLI). GREEN: CI run `47987833644`, `gradlew build` success on Ubuntu and Windows on the first run, including the new generator embedding tests and palette tests. No local build was run per `policy/no-installs-this-machine`.
