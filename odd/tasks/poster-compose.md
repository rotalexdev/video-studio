# Posters on the fast-compose engine (Phase 3)

Objective: Replace the AWT poster builders with pure-Compose poster templates in `:render:cards`, exported through the same generated-source + `FastComposeRunner` path as video frames. Covers and posters both move to the fast engine.
Branch: `feat/poster-compose`.
Delivery strategy: `ask-on-risk`.
Test runner: Gradle `test` (JUnit 5 + `kotlin.test`) via GitHub CI only; no toolchain is installed or run on the recovery machine.

## Specs

S1. User decision (verbatim): "pero podés utilizar el mismo motor de fast con post para esos también si esto funciona lo de fast con vos podés utilizar también para me entiendes" (2026-12-08) — use the same fast-compose engine for posters too, as with the cards.
S2. Templates (legacy posterkit manifest): `cover-statement` "kicker + giant Anton statement (*word* = accent) + sub + footer", `cover-question` "question hook + rule + short answer", `stat-hero` "giant number + suffix + delta chip + M3 ring + label", `quote-poster` "quote + rule + author, 1:1 default", `endcard-follow` "avatar disc (surface ring) + handle + tease + filled button", `endcard-list` "recap title + numbered check cards + button". Covers reuse cover-statement + endcard-follow templates (canonical `cover-stat.png` / `endcard-follow.png` names unchanged).
S3. Export path mirrors frames (§13.4/§13.5): generated preview source per poster with embedded palette roles, rendered by `FastComposeRunner` at density 4 (270x480, quote 270x270), single PNG renamed to the canonical file name. A missing binary is a render error (exit `4` in CLI, §10.3), never silently replaced by the old static renderer — the AWT builders are removed.
S4. `CardPalette` gains the container roles (`primary-container`, `on-primary-container`, `secondary-container`, `on-secondary-container`, `tertiary-container`, `on-tertiary-container`, `surface-container`) with per-role fallbacks; `panel` stays `surface-container-high`.
S5. No build runs on the recovery machine (see Engram `policy/no-installs-this-machine`); verification is GitHub CI `gradlew build` on Ubuntu and Windows with a stub runner. Visual validation of the Compose templates through the fast-compose MCP (like the cards) is part of this unit.

## Tasks

| ID | Spec | Route | Status | Evidence |
|---|---|---|---|---|
| T1 | S4, S5 | inline | completed | RED run `48036451585` (unresolved palette roles/generator/service) |
| T2 | S2, S4 | inline | completed | `CardPalette` container roles + `toColorScheme()`; six Compose templates themed via `MaterialTheme` (commits `370fdf1`, `7770b04`) |
| T3 | S3 | inline | completed | `PosterSourceGenerator` + `ComposePostersService`; covers/posters CLI switched (exit `4` without binary); AWT builders removed (`370fdf1`) |
| T4 | S5 | inline | completed | MCP rendered all six production previews (0 errors); scaffold stacking bug found and fixed (`f28359d`, `4be1c10`) |
| T5 | S1–S5 | inline | completed | GREEN run `48039604279` Ubuntu+Windows at `7770b04` |

## Log

L1 (user, verbatim, 2026-12-08): "pero podés utilizar el mismo motor de fast con post para esos también si esto funciona lo de fast con vos podés utilizar también para me entiendes" — posters must use the same fast-compose engine as the cards.
L2 (assistant): The AWT builders lived in `core/engine` because of the §7.2 isolation rule (Compose only in `render/`) and zero-binary exports. The user explicitly overrides that trade-off for posters: same generated-source + runner path as frames, binary required (exit `4` when missing, like `render video`). Engine stays dependency-clean by generating sources (like `FramesGenerator`) instead of depending on `:render:cards`; field derivation from the script moves into the engine service.
L3 (assistant): Tests-first commit observed RED in CI run `48036451585` (unresolved container palette roles/`PosterSourceGenerator`/`ComposePostersService`). Implementation `370fdf1` went GREEN (`48036907677`), but MCP renders of the production previews exposed a scaffold bug: template content was passed as direct `Box` children, so siblings stacked instead of flowing (`f28359d` wraps content in a `Column`; `4be1c10` drops a leftover argument). At the user's direction the templates were then refactored to the idiomatic Material3 pattern (material-3 + compose-agent skills, Context7 official docs): `MaterialTheme(colorScheme = palette.toColorScheme(), typography = posterTypography())` with role-based colors/typography, and Canvas colors hoisted to composition (reading `colorScheme` inside draw lambdas errors). All six previews re-rendered clean via MCP. Final GREEN: CI run `48039604279` at `7770b04`. AWT builders and their tests are deleted; covers/posters now require the fast-compose binary (exit `4`), matching `render video`.
