# Studio engines: vendored JS visual engines + shell interop (Phase 4)

Objective: Phase 4 engine slice — vendor the legacy visual engines (`cuelib`, `captionkit`, `posterkit`, `m3kit`, `guionstyles`) and the 35 cuelib cards into the web shell resources, publish a manifest, and load them from the Kotlin/JS shell through interop (§14.1).
Branch: `feat/studio-engines`.
Test runner: Gradle + CI distribution guard via GitHub CI only; no toolchain is installed or run on the recovery machine.

## Specs

S1. Engine assets vendored under `studio/web/src/jsMain/resources/engines/` as byte-identical copies of the legacy payload zips: cuelib engine (`cue-engine.js`, `ease.js`, `text.js`, `sketch.js`, `keyed-host.js`), all 35 cuelib cards, `cuelib/assets/fonts.css`, `m3kit/m3kit.js` + `m3kit/vendor/mcu.iife.js`, `captionkit/captionkit.js`, `posterkit/posterkit.js`, `guionstyles/guionstyles.js`. They are the visual source; they are not rewritten in Kotlin/JS in this phase.

S2. `engines/manifest.json` lists `styles` (the fonts stylesheet) and an ordered `scripts` array of `/assets/engines/...` URLs in dependency order: mcu vendor, m3kit, captionkit, cue-engine, ease, text, sketch, keyed-host, the 35 cards sorted by filename, posterkit, guionstyles.

S3. The Kotlin/JS shell loads the manifest at startup: injects the stylesheet, loads every script sequentially, and shows an `#engines-status` summary `CueLib <N> cards · M3Kit · CaptionKit · PosterKit · GuionStyles`. Project loading stays independent: an engine failure updates only the engines status and never blocks the projects list.

S4. i18n adds `engines` ("Engines" / "Motores"), `enginesLoading` ("Loading engines…" / "Cargando motores…"), and `enginesUnavailable` ("Engines unavailable." / "Motores no disponibles.") to both `en.json` and `es.json`; no hardcoded UI copy in the shell.

S5. The CI distribution guard asserts `engines/manifest.json`, `engines/cuelib/engine/cue-engine.js`, `engines/cuelib/cards/impact-open.js`, `engines/cuelib/assets/fonts.css`, `engines/m3kit/m3kit.js`, `engines/m3kit/vendor/mcu.iife.js`, `engines/captionkit/captionkit.js`, `engines/posterkit/posterkit.js`, and `engines/guionstyles/guionstyles.js` exist in `studio/web/build/dist/js/productionExecutable` on Ubuntu and Windows.

S6. No regressions: health, projects, jobs, static/i18n routes, and the acceptance job stay green.

## Tasks

| ID | Specs | Route | Status | Evidence |
|---|---|---|---|---|
| T1 | S5 | inline | completed | RED run `48133062436`: guard fails on missing `engines/manifest.json` before assets exist |
| T2 | S1 | inline | completed | 47 files (45 scripts + fonts.css + manifest) copied with sha256 verification against the zips (commit `cf42ba4`) |
| T3 | S2–S4 | inline | completed | `manifest.json` load order, shell loader + `#engines-status` interop, en/es keys (commit `cf42ba4`) |
| T4 | S1–S6 | inline | completed | CI green `48133929712` (Ubuntu+Windows+acceptance); dist listing shows all engines; README |

## Log

L1 (assistant): The engines are classic-browser scripts attaching globals (`window.CueLib`, `window.M3Kit`, `window.CaptionKit`, `window.PosterKit`, `window.GuionStyles`) and must load in the legacy dependency order; the manifest encodes that order so the Kotlin/JS shell never duplicates it. CueLib exposes `cards()` for the interop summary.

L2 (assistant): Scope is vendoring + loading only. The timeline/preview UI and the 186-check Playwright parity are later units; this unit proves the assets survive the production build and execute in the browser shell.

L3 (assistant): The manifest carries 45 script URLs (mcu → m3kit → captionkit → 5 cuelib engine files → 35 sorted cards → posterkit → guionstyles). The shell loads them sequentially through `HTMLScriptElement` + `suspendCancellableCoroutine`; `#engines-status` reads `CueLib.cards()` plus the engine globals via `window.asDynamic()` + `jsTypeOf`, so the summary is real interop evidence, not a hardcoded string.

L4 (assistant): RED `48133062436` failed exactly at the new guard lines; GREEN `48133929712` passed on Ubuntu and Windows with `manifest.json` and every engine family present in `studio/web/build/dist/js/productionExecutable`. No local build was run per `policy/no-installs-this-machine`.
