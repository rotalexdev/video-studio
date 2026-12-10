# Recipes panel: per-account recipe application in shared (Phase 4/6 pulled forward)

Objective: port the legacy T4 behavior — applying an account recipe is ONE undoable edit that combines theme selection + retiming (gap/hook/cta) + default stacked cards — into `:shared`, with the account recipes served by the existing accounts API.
Branch: `feat/recipes-panel`.
Test runner: Gradle + CI only; logic tests are common tests (JVM), shells compile-verified.

## Specs

S1. **Pure recipe logic (commonMain, tested):** `applyRecipeFrames(cues, recipe, fps = 30)` returns frames with (a) retiming rippled sequentially from frame 0: each cue keeps its duration, stretched by `hookPlusS` for the first cue and `ctaPlusS` for the last cue, with `gapS` seconds inserted between consecutive cues; (b) stacking entries appended (`target` = beatId or `*` for all cues, deduped). Window durations are otherwise preserved so voice always fits. `recipeForAccount(account, recipes)` matches by account id (`null` for blank/unknown).

S2. **`StudioState` recipe ops:** `applyRecipe(recipe)` applies S1 plus sets `themeAccount` (new state field, defaulting to the project account) as ONE undoable edit; `setThemeAccount(account)` switches only the theme (undoable). `load` resets `themeAccount` to the project account.

S3. **Shells:** desktop/Android/web gain a Recipes section: account recipe buttons (from `listAccounts()` → `account.recipe`) applying on click, plus the current theme account display; preview theme resolution prefers `state.themeAccount` over the project account (desktop keeps its bundled-loader fallback).

S4. No regressions: timeline ops, autosave, desktop headless capture, parity boot/API checks and acceptance stay green.

## Tasks

| ID | Specs | Route | Status | Evidence |
|---|---|---|---|---|
| T1 | S1–S2 | inline | completed | RED run `48539973962`: unresolved recipe APIs |
| T2 | S1–S2 | inline | completed | Pure logic + state ops (commit `f6d5ede`) |
| T3 | S3–S4 | inline | completed | Panels in desktop/web/Android; CI green `48542076010` (parity rerun for Playwright install flake); merge on green |

## Log

L1 (assistant): Legacy T4 (p3_core.js): a recipe joins theme + retiming + stacking in a single undo step, horneado from cuentas.yml at build time. Here the same data already lives in the canonical account store (`Account.recipe`) and reaches clients through the accounts API — no baking needed.
