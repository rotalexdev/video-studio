# Render polish: t animation, overlay transparency, fine params (Phase 3)

Objective: Finish the Phase 3 polish the user asked for before Phase 4: cards animate as pure functions of `t` within their cue, stacked overlay cards stop painting opaque full-frame backgrounds, and cue text can carry fine per-card parameters.
Branch: `feat/render-polish`.
Delivery strategy: `ask-on-risk`.
Test runner: Gradle `test` (JUnit 5 + `kotlin.test`) via GitHub CI only; no toolchain is installed or run on the recovery machine. Visual validation through the fast-compose MCP.

## Specs

S1. "Golden rule: cards are pure functions of `t`. `rememberInfiniteTransition`, `withFrameNanos`, `System.currentTimeMillis()`, and real-clock animations are forbidden. Everything is computed from `t` and the parameters." (§13.4) The renderer passes cue-local phase `(frameIndex - startFrame + 1) / durationFrames` plus the cue; a uniform enter (fade/rise in the first quarter) applies to every card, and data-driven cards animate their values (bars, counter, ring, slider, sparkline, unit grid, typewriter reveal, staggered list/chat, strike width, wipe/flip transitions, slow-push inset). Phase `1` (preview default) is the final frame.
S2. Overlay transparency: when a card is drawn as a stack layer above the main card, emphasis/host overlay cards (`emphasis/*`, `host/corner-bubble`, `host/lower-third`, `host/side-panel`) skip their opaque full-frame background and scene placeholder content, so the layers below show through.
S3. Fine parameters: cue text may end with `|params:key=value;key=value`, stripped before display and read by dispatch. Supported keys override parsed defaults per card (e.g. `percent`, `delta`, `value`, `label`, `points`, `filled`, `total`, `current`, `button`, `author`, `name`, `role`, `keyword`, `footer`, `title`, `truth`, `reply`, `options`, `correct`, `items` (list/pop via `;` inside the value is avoided — items stay pipe segments), `leftTitle/leftValue/rightTitle/rightValue`, `new`). Plain cue text keeps working exactly as before.
S4. No build runs on the recovery machine (see Engram `policy/no-installs-this-machine`); verification is GitHub CI `gradlew build` on Ubuntu and Windows plus MCP renders of the production previews (including a mid-phase preview). Standing instruction: "llévalo acabo y termina bien" (2026-12-08) — carry the polish through and finish it properly.

## Tasks

| ID | Spec | Route | Status | Evidence |
|---|---|---|---|---|
| T1 | S1, S4 | inline | completed | RED run `48050790812` (unresolved `Anim`/`parseParams`/`phaseAt`) |
| T2 | S1 | inline | completed | `Anim` helpers, `SceneRenderer.phaseAt`, uniform enter + per-card value animations (commits `e823df0`, `ed774b1`) |
| T3 | S2 | inline | completed | Overlay transparency for emphasis/host stack cards (same commits) |
| T4 | S3 | inline | completed | `CardText.parseParams` + dispatch overrides + keyword footer param (same commits) |
| T5 | S4 | inline | completed | MCP checks clean + mid-phase render; CI green incl. real acceptance (`48054068603`) |

## Log

L1 (user, verbatim, 2026-12-08): "Y con respecto al pulido de de fase 3, la animación po t, transparecia fina, parámetros fino, etc, llevalo acabo y teemina bien" — carry out the Phase 3 polish (t animation, fine transparency, fine parameters) and finish it properly.
L2 (assistant): Explored first: cards are currently static final-frames; `SceneRenderer` resolves cues but drops frame timing beyond selection, and dispatch derives everything from plain `onText`. Design: one `phase` float (0..1 across the cue) threaded renderer → registry → cards, with `Anim` easing primitives so every animation stays a pure function of `t`; structured `|params:` suffix parsed in `CardText` so legacy plain cues are untouched.
L3 (assistant): Tests-first commit observed RED in CI run `48050790812` (unresolved `Anim`/`parseParams`/`phaseAt`). Implementation in `e823df0` plus compile fixes in `ed774b1` (missing `Modifier` import; one overlay pass landed on the neighbouring ChatPlay call from the scripted edit). All eight touched card files pass fast-compose `check` (0 errors), and a mid-phase preview (`ImpactOpenMidPreview`, phase 0.35) plus the final-state previews render correctly via MCP. GREEN: CI run `48054068603` — build Ubuntu+Windows and the real-binary acceptance job (two-render hash determinism holds with animated cards, as every animation is a pure function of phase). No local build was run per `policy/no-installs-this-machine`.
