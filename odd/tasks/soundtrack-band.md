# Soundtrack band in shared: deterministic loop + toggle (Phase 4/6 pulled forward)

Objective: port the legacy T7 soundtrack model — an 8-second deterministic loop seeded per account/style, with band gain, voice ducking and SFX cues — as pure shared logic plus editor state, wired into the three shells. Playback/mixdown rendering stays platform-side (later unit); this unit lands the deterministic loop data and toggle semantics.
Branch: `feat/soundtrack-band`.
Test runner: Gradle + CI only; loop generation is pure and tested common code.

## Specs

S1. **Deterministic loop (commonMain, tested):** `generateBandLoop(seed, style, sampleRate = 24000, durationS = 8.0)` returns PCM16 mono samples. Identical inputs produce identical samples (byte-exact); different seeds/styles differ. Styles: `"percusion"` (seeded noise-burst pattern on an eighth-note grid), `"pulse"` (seeded square-wave bassline), unknown styles fall back to percusion. Peak-normalized to 0.9.

S2. **Levels:** `bandGainLinear(band)` = `10^(gainDb/20)`; `duckGainLinear(band)` = `10^(duckDb/20)` (applied to the loop while voice plays); `sfxGainLinear(band)` likewise for `sfxDb`.

S3. **`StudioState` band fields + ops:** `bandEnabled` (default false), `bandStyle`, `bandGainDb`, `bandDuckDb`, `bandSfx` (list). `toggleBand(enabled)` and `setBand(band: Band)` are undoable state transitions that also bump revision (one edit each); `load` resets to disabled with defaults. `loopSeedFor(account, style)` = stable hash of `"<account>|<style>"`.

S4. **Shells:** a Soundtrack section in desktop/Android/web: enable toggle, style label, and the effective gains readout. Toggling flows through the shared ops (autosave persists on the next save).

S5. No regressions: recipes/timeline/autosave tests, desktop headless capture, parity boot/API checks and acceptance stay green.

## Tasks

| ID | Specs | Route | Status | Evidence |
|---|---|---|---|---|
| T1 | S1–S3 | inline | completed | RED runs `48559910593`/`48562261435`: absent loop/state APIs, snapshot-model mismatch in undo |
| T2 | S1–S3 | inline | completed | Deterministic loop + level math + band state (commits `63fec07`, `ad63593`, `c120f8d`) |
| T3 | S4–S5 | inline | completed | Soundtrack sections in desktop/web/Android; CI green `48565890471`; PR; merge on green |

## Log

L1 (assistant): Legacy T7 (p3_core.js §444): seeded PRNG loop (8s), per-style synth (percusion et al.), normalize to peak, ducking against voice, SFX at hook/cta. This unit ports the deterministic loop + level model + toggle semantics; audible playback (WebAudio/AAudio/desktop) and mixdown rendering are follow-up units.

L2 (assistant): GREEN `48565890471`. Notable refactor forced by the tests: undo snapshots now cover the whole editable slice (project + theme + band) via `StateSnapshot`, so undoing a band/recipe/theme change restores those fields too — project-only snapshots silently dropped them. Loop generation is byte-deterministic (seeded LCG), styles percusion/pulse with percusion fallback, peak-normalized; playback/mixdown remains a follow-up unit.
