# Procedural audio engine (idea 38)

Pure Kotlin PCM synthesis in the JVM engine, beside TTS:
`core/engine/.../audio/procedural/` plus the
`video-studio audio procedural` CLI command. Zero dependencies,
zero network, no external process. The engine produces a WAV
file; mixing it into a video is a later, separate decision.

## Honest limits

This sounds like a synthesizer, not an orchestra. It does not
replace TTS and it is not licensed music. Square/saw oscillators
use PolyBLEP anti-aliasing; triangle is the naive piecewise
form; noise goes through a one-pole lowpass. Peak is ceilinged
to -1 dBFS by construction (final gain), and tests assert peak
and RMS with `WavAnalyzer` — peak/RMS are not LUFS, and no
loudness normalization is claimed: final loudness belongs to
the mix stage.

## Determinism

All randomness comes from mulberry32 (public-domain 32-bit PRNG
by bryc, 2019), implemented in `Mulberry32.kt` and named here
per the determinism contract. Pattern generation consumes one
seeded stream in step order; per-note noise/pluck excitation
uses streams seeded per step. Same seed + same parameters
always render byte-identical WAV bytes (sha256-proven in
tests); a different seed yields a different pattern.

## Voices and presets

Voices are pure functions of parameters and sample index:
oscillators (sine/triangle/square/saw), ADSR envelope, FM pair,
Karplus-Strong pluck, one-pole lowpass filtered noise.

Presets are data, not code branches: `pulse` (PolyBLEP square,
minor pentatonic, 124 BPM), `arp` (Karplus-Strong pluck, 132 BPM),
`pad` (FM, slow attack, 84 BPM), plus one-shots `sfx-sweep`
(sine chirp up), `sfx-blip` (short sine burst) and `sfx-noise`
(filtered noise burst).

## Sequencer and output

Step grid derives from tempo; onsets land on exact sample
boundaries at `round(step * samplesPerStep)`. Output is stereo
16-bit PCM WAV at 48000 Hz with exactly the requested frame
count, raised-cosine head/tail fades (no clicks), and the
-1 dBFS ceiling applied as final gain.

Declared RMS gates (WavAnalyzer, dBFS): pulse/pad
-32..-5, arp (sparse pluck) -40..-5, SFX presets -40..-5.

## Caps and rejections

Named rejections (`ProceduralException`) fire before any file
is written: unknown preset, duration outside (0, 300] seconds,
tempo outside [40, 240] BPM, non-finite tempo/duration. The
CLI additionally refuses to overwrite an existing output
without `--force`. Worst-case in-memory mix at the 300 s cap
is a 14.4M-frame stereo `FloatArray` (~115 MB) — typical beds
render in a few MB.

## Usage

```bash
video-studio audio procedural --preset pulse --seed 7 --duration 30 --out bed.wav
video-studio audio procedural --preset sfx-sweep --seed 3 --out sweep.wav --json
```
