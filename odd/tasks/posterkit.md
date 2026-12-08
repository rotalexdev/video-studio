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
| T1 | S2, S5 | inline | in progress | Builder tests first (dimensions, canonical names, blank-script rejection); RED observed in CI |
| T2 | S1–S4 | inline | pending | Domain `PosterKind` additions + `PosterKitBuilder` (6 templates) |
| T3 | S1 | inline | pending | CLI `posters build` + registration + README |
| T4 | S1–S5 | inline | pending | CI green Ubuntu+Windows; PR; merge on green |

## Log

L1 (user, verbatim, 2026-12-08): "Sigue y por favor no pares más a cada rato, sigue trabajando hasta terminar yoda la fase completa, no pares" — keep going until Phase 3 is complete.
L2 (assistant): Recovered the legacy posterkit payload (`posterkit.zip`: manifest, JS engine, QA PNGs) and ported its field/default/layout contract from `engine/posterkit.js` instead of inventing layouts: token-pure colors, kicker chip, `*word*` accent, rule, footer cta/tag, delta chip + ring for stat-hero, avatar/handle/tease/button endcard, numbered check list endcard. `covers build` keeps its two simplified posters untouched; `posters build` writes the six template files.
