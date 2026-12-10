# Soundtrack mixdown: deterministic band + voice mixing (T7 core, Phase 4/6 pulled forward)

Objective: port the legacy T7 mixdown math into `:shared` — render the band loop under the voice with automatic ducking and synthesized SFX at beat starts — as a pure, byte-deterministic function over PCM samples. Audible playback stays platform-side; this unit produces the mixed samples (and WAV bytes) every client and the render pipeline can share.
Branch: `feat/band-mixdown`.
Test runner: Gradle + CI only; all assertions are pure-buffer math (no audio devices).

## Specs

S1. **Styles:** extend `generateBandLoop` styles to the legacy three — `percusion` (150 BPM kicks/snare/hats/bass), `pad` (two detuned chords with crossfade + sub pulse), `piano` (120 BPM sixteenth arpeggio with air shimmer) — still deterministic per seed and peak-normalized to 0.85 like the legacy (`bandaNormalize(out, 0.85)`). Unknown styles fall back to pad (legacy default branch). `BAND_STYLES = [percusion, pad, piano]`.

S2. **SFX synth:** `generateSfx(kind)` for `impact` (hook, 0.6s), `shimmer` (cta, 0.5s) and `tick` (others, 0.09s), seeded by `sfx|<kind>`, peak-normalized to 0.9. `sfxKindForBeat(beatId)`: starts with `hook` or equals `primer` → impact; starts with `cta` or equals `ultimo` → shimmer; else tick.

S3. **Mixdown:** `mixBandWithVoice(voice: ShortArray, band: Band, loop: ShortArray, sfxEvents: List<Pair<Int, ShortArray>>, sampleRate)` returns mono PCM16 of the voice length: loop tiles at `bandGain` base level, ducks by `duckGain` while voice windows are active (per-sample: voice sample non-zero ⇒ ducked; immediate transitions like the legacy gain-event ramps' steady state), SFX added at their mixed level (`sfxDb`) at event offsets, soft-clipped by peak rescale if exceeding 1.0. Deterministic for identical inputs.

S4. **SFX targets:** `sfxEventsFor(cues, sfxEntries, frameToSample)` resolves recipe sfx entries (`primer`/`ultimo`/exact-or-prefix beat match, first match per entry) to `(sampleOffset, kind)` pairs sorted by offset.

S5. No regressions: band state/toggle, existing loops determinism tests (updated for the new percusion), shells, parity and acceptance stay green.

## Tasks

| ID | Specs | Route | Status | Evidence |
|---|---|---|---|---|
| T1 | S1–S4 | inline | completed | RED run `48610168564`: absent synths/mixer |
| T2 | S1–S4 | inline | completed | Legacy-faithful synths + mixer (commit `32dcf92`) |
| T3 | S5 | inline | completed | CI green `48611439336` (Ubuntu+Windows+parity+acceptance); PR; merge on green |

## Log

L1 (assistant): Legacy T7 (§444 p3_core.js): seeded PRNG loop per style (percusion aggressive, pad calm, piano arpeggiated), synthesized SFX (impact/shimmer/tick), ducking gain events following live voice windows, mixed in the same OfflineAudioContext as the T1 mixdown (deterministic). This unit ports that math to pure Kotlin PCM so every client and the render pipeline share identical output.

L2 (assistant): GREEN `48611439336` first try. The percusion synth was rewritten to the legacy pattern (150 BPM kick sweep/snare/noise hats/bass stab), pad and piano ported with their chord sets and envelopes; normalization is 0.85 like the legacy. `pulse` is retired as a style name (unknown styles now fall back to pad, matching the legacy default branch) — the earlier band test was updated accordingly. Mixdown ducks per-sample while voice is non-silent and peak-rescales mixtures over full scale.
