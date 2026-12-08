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
| T1 | S4, S5 | inline | in progress | Palette/generator/service tests first; RED observed in CI |
| T2 | S2, S4 | inline | pending | `CardPalette` container roles + six Compose templates with previews |
| T3 | S3 | inline | pending | `PosterSourceGenerator` + `ComposePostersService`; covers/posters CLI switched; AWT builders removed |
| T4 | S5 | inline | pending | MCP render of the six production previews; images shown |
| T5 | S1–S5 | inline | pending | CI green Ubuntu+Windows; PR; merge on green |

## Log

L1 (user, verbatim, 2026-12-08): "pero podés utilizar el mismo motor de fast con post para esos también si esto funciona lo de fast con vos podés utilizar también para me entiendes" — posters must use the same fast-compose engine as the cards.
L2 (assistant): The AWT builders lived in `core/engine` because of the §7.2 isolation rule (Compose only in `render/`) and zero-binary exports. The user explicitly overrides that trade-off for posters: same generated-source + runner path as frames, binary required (exit `4` when missing, like `render video`). Engine stays dependency-clean by generating sources (like `FramesGenerator`) instead of depending on `:render:cards`; field derivation from the script moves into the engine service.
