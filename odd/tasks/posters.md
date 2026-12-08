# Posters / covers (Phase 3)

Objective: Add the poster builder rendering the statement cover and follow endcard PNGs in the bundled account theme, exposed as `covers build`.
Branch: `feat/posters`.
Delivery strategy: `ask-on-risk`.
Test runner: Gradle `test` (JUnit 5 + `kotlin.test`) via GitHub CI only; no toolchain is installed or run on the recovery machine.

## Specs

S1. "`render/posters`: `posterkit` port (covers/posters 1080×1920 and 1080×1080)." (§13.10) Statement cover text is the first beat's `on_text` (fallback `voz`), uppercased; the follow endcard text is the first sentence of the last beat's voice. Both render deterministically with JDK `java.awt` only: dark-surface background, on-surface foreground, primary accent bar/kicker, word-wrapped centered bold sans with deterministic shrink-to-fit.
S2. Output files are the canonical legacy names: `cover-stat.png` and `endcard-follow.png`, defaulting to 1080×1920 (1080×1080 supported by size parameters). Results report kind, path, width, and height; no timestamps or randomness enter the layout.
S3. CLI: `covers build <script.yaml> --theme-account <id> --out-dir <dir>`. Missing or malformed script, unknown theme account, and beat-less/blank-hook scripts exit `5`.
S4. No build runs on the recovery machine (see Engram `policy/no-installs-this-machine`); verification is GitHub CI `gradlew build` on Ubuntu and Windows. This unit was executed by a delegated worker on disjoint edit surfaces while the card foundation ran inline in a separate worktree; the parent reviewed its diff and owns commits/PR/merge.
S5. The legacy golden templates (stat-hero value/percent split, SEGUIR button, handle line — from posterkit's own specs) are not reproduced by this simplified deterministic layout; recorded as known divergence, not silently claimed as parity.

## Tasks

| ID | Spec | Route | Status | Evidence |
|---|---|---|---|---|
| T1 | S1, S2 | delegated (worker) | completed | `PostersBuilder` + domain kinds/results, reviewed by parent |
| T2 | S3 | delegated (worker) | completed | `covers build` CLI + README, reviewed by parent |
| T3 | S1–S5 | inline (parent) | completed | GREEN run `47962316283` Ubuntu+Windows on the reviewed worker diff |

## Log

L1 (user, verbatim, 2026-12-07): "Bueno seguimos entonces y sin parar y si es posible hacer cosas en paralelo" — continue Phase 3, in parallel where possible.
L2 (assistant): Delegated this unit to a worker on branch `feat/posters` with disjoint edit surfaces while the card foundation ran inline in an isolated worktree. The worker returned uncommitted changes plus a design summary (headless AWT honored, no line comments, exit-5 coverage, known divergences from the legacy posterkit templates recorded in S5); the parent reviewed the diff before committing.
L3 (assistant): Parent review found no compile or contract issues (mixed Int/Double comparison and the computed enum `fileName` are both valid Kotlin/kotlinx). GREEN: CI run `47962316283`, `gradlew build` success on Ubuntu and Windows on the first run, including the headless AWT dimension tests. No local build was run per `policy/no-installs-this-machine`.
