# Timeline editor in shared: cue bars, seek, move and resize (Phase 4/6 pulled forward)

Objective: the first real editor surface in `:shared` — a timeline component (cue bars, playhead, tap-to-seek, drag-to-move, edge-drag resize) with pure, tested frame arithmetic, wired into the desktop, Android and web shells. This is the surface the legacy parity checks (edits/drag) will exercise next.
Branch: `feat/timeline-editor`.
Test runner: Gradle + CI only; logic tests are common tests running on JVM, shells compile-verified (desktop headless capture included).

## Specs

S1. **Pure frame logic (commonMain, tested):** `cueAtFrame(cues, frame)` (first cue containing the frame), `frameAtX(xPx, pxPerFrame)`, `moveCueFrames(cues, beatId, newStart)` (preserves duration, clamped at the previous end, following cues ripple by the same delta), `resizeCueFrames(cues, beatId, newStart?, newEnd?)` (duration ≥ 1; start clamped by the previous end, end ripples following cues), and `hitTestTimeline(cues, xPx, pxPerFrame, edgeTolerancePx)` returning the cue and zone (move / resize-start / resize-end / none). Unknown beats are no-ops returning the same list contents.

S2. **`StudioState` ops:** `moveCue(beatId, newStart)` and `resizeCue(beatId, newStart, newEnd)` go through `editProject` (undo snapshot, dirty, redo cleared) using S1.

S3. **`StudioTimeline` composable (commonMain):** full-width bar strip (fixed height) drawing one bar per cue (selected highlighted), a playhead line at `playheadFrame`, tap-to-seek (selects the cue at the frame when present), drag on a bar body to move it, drag on either edge to resize — all applied through `onStateChange` with the S2 ops. Layout math (`widthPx / totalFrames`) is part of S1 and shared with tests.

S4. **Shell wiring:** desktopApp and webApp render the timeline under the preview (replacing the playhead slider), androidApp below its preview. Cue list click-selection and text editing keep working unchanged; the playhead shown by preview and timeline always come from the same `StudioState`.

S5. No regressions: shared/desktop/android/webApp/spike builds, API tests, web distribution and acceptance stay green.

## Tasks

| ID | Specs | Route | Status | Evidence |
|---|---|---|---|---|
| T1 | S1–S2 | inline | completed | RED runs `48432295533`/`48434169481`: absent logic + ripple clamp corrections |
| T2 | S1–S3 | inline | completed | Pure logic (ripple move/resize), state ops, `StudioTimeline` (commits `edaa570`, `871e59f`, `e5a55b8`) |
| T3 | S4–S5 | inline | completed | Desktop/web/Android wired; CI green `48439337622`; PR; merge on green |

## Log

L1 (assistant): Sequencing after the parity harness: timeline is the first editor surface the legacy checks exercise (edits section: text, swap, hide, stack, edge drag), so it lands in shared code first and the desktop/Android/web shells consume it. Stacking/hiding operations remain for the next parity batch.

L2 (assistant): GREEN `48439337622` across all four jobs. Notable: Windows Wasm webpack needed `@js-joda/core` pinned via `YarnRootExtension.resolution(...)` (the transitive resolution fails there intermittently); timeline semantics settled on ripple — moving/extends a cue shifts following cues by the same delta, matching sequential beat timelines.
