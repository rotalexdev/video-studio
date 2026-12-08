# Posterkit templates + `posters build` (Phase 3)

Objective: Ship the six legacy posterkit templates as a deterministic AWT builder behind `posters build <script> --theme-account <id> --out-dir <dir>`, complementing the simplified covers from `covers build`.
Branch: `feat/posterkit`.
Delivery strategy: `ask-on-risk`.
Test runner: Gradle `test` (JUnit 5 + `kotlin.test`) via GitHub CI only; no toolchain is installed or run on the recovery machine.

## Specs

S1. "covers build [--slug]" and "posters build [--slug]" are separate commands (§10.1). Templates (legacy posterkit manifest): `cover-statement` "kicker + giant Anton statement (*word* = accent) + sub + footer", `cover-question` "question hook + rule + short answer", `stat-hero` "giant number + suffix + delta chip + M3 ring + label", `quote-poster` "quote + rule + author, 1:1 default", `endcard-follow` "avatar disc (surface ring) + handle + tease + filled button", `endcard-list` "recap title + numbered check cards + button".
S2. Hard rules from the legacy skill: "Determinism. A poster is a single absolute state" and "Token purity. Zero hex in the engine; everything reads `var(--md-sys-color-*)`". Port: colors only from the bundled dark-scheme `ThemeTokens` roles (with the covers builder's fallback style), layout a pure function of script + theme + size; no timestamps or randomness.
S3. Aspect defaults: 1080x1920 (9:16) for covers/endcards, 1080x1080 (1:1) for `quote-poster`. Output file names are the template ids: `cover-statement.png`, `cover-question.png`, `stat-hero.png`, `quote-poster.png`, `endcard-follow.png`, `endcard-list.png`.
S4. Field derivation from a script (no specs.json input in v1): kicker/handle from the account, statement/question from the first beat, stat value/percent/delta from the first number tokens, quote from the first beat's voice, list items from the first beats. Rendering uses JDK `java.awt` only (same constraint as covers); the legacy Anton display font and Chromium export are documented divergences, as with covers.
S5. No build runs on the recovery machine (see Engram `policy/no-installs-this-machine`); verification is GitHub CI `gradlew build` on Ubuntu and Windows. Standing instruction: "sigue y por favor no pares más a cada rato, sigue trabajando hasta terminar yoda la fase completa, no pares" (2026-12-08).

## Tasks

| ID | Spec | Route | Status | Evidence |
|---|---|---|---|---|
| T1 | S2, S5 | inline | completed | RED run `48033140729` (unresolved `PosterKitBuilder`/kinds) |
| T2 | S1–S4 | inline | completed | Domain `PosterKind` additions + `PosterKitBuilder` (6 templates) (commit `631c553`) |
| T3 | S1 | inline | completed | CLI `posters build` + registration + README (commit `631c553`) |
| T4 | S1–S5 | inline | completed | GREEN run `48033588728` Ubuntu+Windows first try at `631c553` |

## Log

L1 (user, verbatim, 2026-12-08): "Sigue y por favor no pares más a cada rato, sigue trabajando hasta terminar yoda la fase completa, no pares" — keep going until Phase 3 is complete.
L2 (assistant): Recovered the legacy posterkit payload (`posterkit.zip`: manifest, JS engine, QA PNGs) and ported its field/default/layout contract from `engine/posterkit.js` instead of inventing layouts: token-pure colors, kicker chip, `*word*` accent, rule, footer cta/tag, delta chip + ring for stat-hero, avatar/handle/tease/button endcard, numbered check list endcard. `covers build` keeps its two simplified posters untouched; `posters build` writes the six template files.
L3 (assistant): Tests-first commit observed RED in CI run `48033140729` (unresolved `PosterKitBuilder` and new `PosterKind` entries). Implementation in `631c553`: five new `PosterKind` entries (existing kinds untouched), `PosterKitBuilder` rendering all six templates with token-pure dark-scheme colors, deco washes, accent-word display text, stat ring/delta chip, avatar endcard, and numbered check list; CLI `posters build` with exit `5` on script/theme/blank-content errors. GREEN: CI run `48033588728`, `gradlew build` success on Ubuntu and Windows on the first run, including the new tests (six canonical file names/kinds, 1080x1920 vs 1080x1080 aspects, beatless rejection). No local build was run per `policy/no-installs-this-machine`; the Anton font and Chromium export remain documented divergences (bold sans AWT, like covers).
