# Render cards — Compose production module (Phase 3)

Objective: Port the fast-compose MCP-validated spike (35/35 previews) into a production `render/cards` Gradle module: palette, scene types matching the generated `Frames.kt` contract, the 35 composables, and the registry + scene renderer dispatch.
Branch: `feat/render-cards`.
Delivery strategy: `ask-on-risk`.
Test runner: Gradle `test` (JUnit 5 + `kotlin.test`) via GitHub CI only; no toolchain is installed or run on the recovery machine.

## Specs

S1. "Each card has a `CardSpec` (id, category, parameters, text slots, minimum/maximum duration) and a pure `@Composable`." (§13.9) "Each card has a `CardSpec` ... `CardRegistry` maps id → composable and validates parameters." The module provides all 35 legacy ids from §13.9: bg (1), camera (1), data (8), emphasis (4), host (4), narrative (7), text (6), transition (4).
S2. "Pure JVM modules use `kotlin("jvm")`; Compose render modules use the Compose plugin **only** in `render/`, isolated from the rest." (§7.2) "`fast-compose` 0.3.0 uses Compose 1.12.2. The `render/cards` module must compile against a compatible version and, preferably, render **from source**" (§7.3). Versions come from the external catalog only (`rootLibs`), never declared in module builds.
S3. Generated chunk sources import `com.rotalex.videostudio.render.CardRegistry`, `.Scene`, `.SceneCue`, `.SceneRenderer` and call `SceneRenderer.render(scene = ..., frameIndex = ..., registry = CardRegistry)` (pinned by `FramesGenerator`). The module must provide exactly that contract. Cards are pure functions of their parameters: no clocks, no infinite transitions (§13.4 golden rule).
S4. The visual designs are the spike ones the user saw and approved, rendered at 270×480 via the fast-compose MCP (35/35 previews, 0 errors, 0 warnings): "puedes ir mostrándome por aquí las imágenes" (2026-12-08). Colors become a `CardPalette`; the default palette is the spike palette, and `CardPalette.from(ThemeTokens)` maps M3 roles (`surface`, `on-surface`, `on-surface-variant`, `primary`, `on-primary`, `surface-container-high`).
S5. No build runs on the recovery machine (see Engram `policy/no-installs-this-machine`); verification is GitHub CI `gradlew build` on Ubuntu and Windows. Real fast-compose binary rendering of the production sources stays pending acceptance on a capable machine.
S6. User authorization (verbatim): "Bueno, empieza a hacerlo" (2026-12-08).

## Tasks

| ID | Spec | Route | Status | Evidence |
|---|---|---|---|---|
| T1 | S1, S5 | inline | completed | RED run `47980672942` (unresolved `CardRegistry`/`CardPalette`/`CardText`); module config itself resolved |
| T2 | S3, S4 | inline | completed | `CardPalette` + `from(ThemeTokens)`, `Scene`/`SceneCue` typealiases, `SceneRenderer.render` (commit `e75a3dc`) |
| T3 | S1, S4 | inline | completed | 35 composables ported mechanically from `/tmp/opencode/card-spike/` with a `palette` parameter (commit `e75a3dc`) |
| T4 | S1, S3 | inline | completed | `CardRegistry` ids + dispatch over cue text (`|` segments, percents, number tokens; spike defaults as fallback); unknown ids throw (commit `e75a3dc`) |
| T5 | S1–S6 | inline | completed | GREEN run `47981193556` Ubuntu+Windows first try at `e75a3dc` |

## Log

L1 (user, verbatim, 2026-12-08): "Bueno, empieza a hacerlo" — start the production integration of the MCP-validated card spike.
L2 (assistant): Explored first: the version catalog (`io.github.alexanderrotela20.catalog:1.2.7`) already carries `org.jetbrains.compose` 1.11.1, the Kotlin compose-compiler plugin, and JetBrains Compose UI/foundation/material3/tooling-preview libraries, so the module needs no new versions. `FramesGenerator` already pins the render-package contract (S3); engine `CardRegistry` keeps the specs/validation and the new module maps id → composable, reusing domain `Scene`/`SceneCue` via typealiases so generated sources compile unchanged. Dispatch parses structured cue text (`|` segments, percents, number tokens) and falls back to the spike preview data when a cue carries plain text only.
L3 (assistant): Tests-first commit `433679a` observed RED in CI run `47980672942` (unresolved references in `CardModuleTest`; Gradle configuration with the Compose plugins resolved fine). Implementation `e75a3dc`: the six spike files were ported mechanically (package, palette parameter, color roles → `palette.*`, previews kept), plus `CardPalette` (default = spike palette; `from(ThemeTokens)` maps surface/on-surface/on-surface-variant/primary/on-primary/surface-container-high with per-role fallback), scene typealiases, `CardText` helpers, the 35-id dispatch (`CardRegistry.Card`), and `SceneRenderer.render` matching the generated call. GREEN: CI run `47981193556`, `gradlew build` success on Ubuntu and Windows on the first run, including the new module tests (registry parity with the engine specs, palette mapping/fallbacks, cue-text helpers). Known v1 limits: dispatch draws the cue's main card only (stack overlays are validated by the engine but not drawn yet), and `SceneRenderer` uses the default palette because generated scenes carry only the theme account name today — per-account theming lands when the generator embeds tokens. No local build was run per `policy/no-installs-this-machine`; real fast-compose rendering of production sources remains pending a capable machine.
