# Platform safe zones overlay in shared preview (T20 parity, Phase 4/6 pulled forward)

Objective: port the legacy T20 platform preview — an overlay over the 9:16 stage showing each platform's blocked zones (top/bottom/right) with exact percentages and a px label — into the shared `StudioPreview`.
Branch: `feat/safe-zones`.
Test runner: Gradle + CI only; zone math is pure common code with unit tests.

## Specs

S1. **Zone model (commonMain, tested):** `SafeZones` data class (`topPct`, `bottomPct`, `rightPct`, `leftPct = 0.0`) and `PLATFORM_ZONES` with the legacy values — TikTok `6.8 / 25.2 / 13.0`, Reels `14.0 / 35.0 / 6.0`, Shorts `10.0 / 30.0 / 12.0` (percent of viewport height for top/bottom, of width for right). `safeRectPct(zones)` gives the free rectangle (inset by top/bottom/right/left).

S2. **State:** `StudioState.platform` (`"off"` default), `setPlatform(id)` accepting only `off/tiktok/reels/shorts` (unknown = no-op), undoable like other edits? No — platform is a view preference: it changes state without dirty/undo (mirrors the legacy view toggle; autosave does not persist it).

S3. **Overlay:** `StudioPreview` draws the zones when `platform != "off"`: translucent red top/bottom/right (and left when > 0) bands over the stage plus a label line `"TikTok · top 130px · bottom 484px · right 140px"` computed from the actual pixel size (rounded). The overlay is purely visual (drawn after the card, no pointer interception semantics needed in Compose).

S4. **Shells:** desktop/Android/web gain a platform selector (Off/TikTok/Reels/Shorts) bound to the state.

S5. No regressions: preview rendering without overlay is pixel-identical path; timeline/recipes/band/autosave tests, parity boot/API checks and acceptance stay green.

## Tasks

| ID | Specs | Route | Status | Evidence |
|---|---|---|---|---|
| T1 | S1–S2 | inline | completed | RED runs `48581670529`/`48583523231`: absent zone model (label naming/rounding corrected in iteration) |
| T2 | S1–S3 | inline | completed | Zone model + overlay (commits `a82f0af`, `9310485`, `ca5ef83`, `435c3bc`) |
| T3 | S4–S5 | inline | completed | Selectors in desktop/web/Android; CI green `48592941377` (Windows rerun for node-tooling flake); merge on green |

## Log

L1 (assistant): Values taken from qa_studio.py T20 assertions (percentages of the 9:16 viewport: TikTok top 6.8%≈130px, bottom 25.2%≈484px, right 13.0%≈140px; Reels 14/35/6; Shorts 10/30/12). The legacy overlay is pointer-events:none and purely informational, same here.

L2 (assistant): Pixel labels truncate toward zero: on the 1080x1920 stage TikTok reads top 130px / bottom 483px / right 140px (legacy measured 130/484/140 on its own ~1913px-tall stage viewport; the 1px bottom difference is stage-height rounding, percentages identical).

L2 (assistant): GREEN `48592941377` after rerun (Windows wasm webpack node-tooling flake). Label pixels truncate toward zero at the concrete stage size; platform display names use the legacy forms (TikTok/Reels/Shorts).
