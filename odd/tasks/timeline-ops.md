# Timeline operations batch: stack, hide, duplicate, delete cues (Phase 4/6 pulled forward)

Objective: the remaining legacy timeline operations in `:shared` — stack a card onto a cue, hide/show a cue, duplicate a cue (ripple insertion), and delete a cue (ripple collapse) — with the cue context actions wired into the desktop, Android and web shells.
Branch: `feat/timeline-ops`.
Test runner: Gradle + CI only; logic tests are common tests (JVM), shells compile-verified (desktop headless capture included).

## Specs

S1. **Pure frame logic (commonMain, tested):**
- `stackCardFrames(cues, beatId, card)`: appends `card` to the cue's stack (blank card or missing beat = no-op; duplicates allowed, order preserved).
- `unstackCardFrames(cues, beatId, card)`: removes the first matching stack entry.
- `setCueVisibleFrames(cues, beatId, visible)`: `visible = false` sets `onScreen = null` (rendered as the quiet stage / skipped layers); `true` restores `"text/keyword-pop"` when a custom restore screen is not provided by the caller variant below.
- `duplicateCueFrames(cues, beatId)`: inserts a copy with id `"<beatId>-copy"` (suffix `-2`, `-3`, … until unique) right after the source with the same duration; every following cue ripples by the copy duration.
- `deleteCueFrames(cues, beatId)`: removes the cue (unknown beat = no-op); every following cue shifts back by the removed duration so the timeline stays packed.

S2. **`StudioState` ops:** `stackCard(beatId, card)`, `unstackCard(beatId, card)`, `hideCue(beatId)`, `showCue(beatId, screen = "text/keyword-pop")`, `duplicateCue(beatId)`, `deleteCue(beatId)` — all through `editProject` (undo snapshot, dirty, redo cleared; no-ops return the same state). Deleting the selected cue moves selection to the next remaining cue (or null); duplicating selects the copy.

S3. **Shell actions:** in each client, under the cue editor: *Stack keyword card* and *Clear stack* buttons for the selected cue, *Hide/Show* toggle, *Duplicate* and *Delete* buttons. Buttons act on `selectedBeatId` and are disabled without a selection.

S4. No regressions: shared/desktop/android/webApp tests, timeline logic, preview rendering path (hidden cues leave the frame to the quiet stage; stacked layers render through existing `SceneRenderer.layers`), parity boot/API checks and acceptance stay green.

## Tasks

| ID | Specs | Route | Status | Evidence |
|---|---|---|---|---|
| T1 | S1–S2 | inline | completed | RED run `48501628702`: unresolved ops functions |
| T2 | S1–S2 | inline | completed | Pure logic + state ops (commit `8d9e9df`) |
| T3 | S3–S4 | inline | completed | Buttons in desktop/web/Android; CI green `48502153102`; PR; merge on green |

## Log

L1 (assistant): Legacy parity edits section includes text swap, hide, stack and edge drag; timeline drag/resize landed in the previous unit, these four operations complete the set. Semantics follow the packed sequential timeline: duplicate/delete ripple by cue duration so frames stay contiguous.
