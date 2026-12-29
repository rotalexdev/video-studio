# Pure motion core (`Motion` / `SeededRandom` / `Noise`)

Hand-written, dependency-free Kotlin in `:render:cards`
(`render/cards/src/commonMain/kotlin/com/rotalex/videostudio/render/Motion.kt`,
`SeededRandom.kt` and `Noise.kt`), interpreted from source by fast-compose
like every other card file. No Canvas, no clocks, no state between
frames: every value is a pure function of its inputs.

## Phase-vs-seconds contract

Cards receive only cue-local `phase` (0..1) and do not know cue
duration or fps, so the core exposes exactly two families:

- **Phase family** (for cards): normalized springs/easings over
  `phase`. A normalized spring is parameterized by `omegaT` =
  ω·duration (dimensionless) and damping ratio `zeta`; it is
  evaluated as the seconds spring at `t = phase`, `ω = omegaT`
  (`springPhase`). Phase presets are chosen so the value has
  settled to within 0.002 of 1.0 by `phase = 1`.
- **Seconds family** (for engine/editor code that knows durations):
  `springAt(tSeconds, omega, zeta)` with real ω in rad/s.

`springAt` is the closed-form unit step response of a damped
harmonic oscillator (underdamped / critically damped /
overdamped branches, no integration ever). Guards: `t <= 0` ⇒ 0;
`ω <= 0` ⇒ instant step; `ζ < 0` clamped to 0 (undamped
`1 − cos(ωt)`); `|ζ−1| < 1e-6` takes the critical branch.

## Presets

Phase presets: `springMorph` (omegaT 9, zeta 0.85), `springSoft`
(7, 0.65), `springSnap` (12, 0.55), `springSettle` (8, 1.0 — no
overshoot).

Seconds presets (parameter pairs for `springAt`): MORPH
(ω=14, ζ=0.85), FAST (22, 0.90), SLOW (8, 0.95), SOFT (10, 0.70),
CAM (6, 1.00), BOUNCY (16, 0.45).

Easings: linear, quad/cubic/quart/quint (in/out/inOut), sine,
expo, circ, back, bounce, elastic (in/out/inOut), plus CSS
`cubicBezier(x, x1, y1, x2, y2)` and presets `easeOvershoot`
(0.20, 1.40, 0.35, 1.00), `easeSoftOut` (0.16, 1.00, 0.30, 1.00),
`easeSettle` (0.34, 1.30, 0.64, 1.00). All easings clamp the input
to 0..1 and hit f(0)=0, f(1)=1 exactly; back/bounce/elastic outputs
legitimately exit [0,1] and are not clamped.

Also: `segment`, `staggerPhase` / `staggerPhaseCenter` (raw,
uneased windows), `lerp` (unclamped t), `remap` (input clamped),
`quantize` (stepped phase), and `track` — keyframe tracks as a
pure sum of step responses over parallel `FloatArray`s.

`SeededRandom` is mulberry32 (32-bit state wrapping mod 2^32;
same seed ⇒ same sequence in any render order) with `nextFloat`,
`nextFloat(min, max)`, `nextInt(bound)`, `nextBoolean`, and the
stateless per-index `hash01(seed, index)` that presets should
prefer. Interpreter note: the state is held in a masked `Long`
because fast-compose has no `ushr` binding on `Int` or `Long`
(see the Step 6 addendum in `docs/fastcompose-api-probe.md`);
outputs are bit-identical to the `Int` formulation.

## Worked example (future card use)

```kotlin
@Composable
fun HeroCard(phase: Float, palette: CardPalette) {
    val pop = Motion.springSnap(phase)          // hero arrival, overshoot OK
    val settle = Motion.easeOutCubic(phase)     // supporting elements
    Box(
        modifier = Modifier.graphicsLayer {
            scaleX = 0.85f + 0.15f * pop        // scale only, never alpha/color
            scaleY = 0.85f + 0.15f * pop
        },
    ) { /* … */ }
    val jitter = SeededRandom.hash01(42L, 3)    // stable per-index value
}
```

## Integration rules vs `Anim`

- `Motion.easeInCubic` / `easeOutCubic` / `easeInOutCubic` /
  `easeOutBack` return values **identical** to their `Anim`
  counterparts (they delegate; a sweep test pins this). `segment`
  delegates to `Anim.segment`; `clamp01` is reused via
  `Anim.clamp01`. Nothing forks `Anim` semantics.
- `Anim.staggered` (window math already eased with easeOutCubic,
  default span 0.55) is unchanged for current cards.
  `Motion.staggerPhase` is the raw window primitive future presets
  feed into any easing/spring — deliberately different; do not
  "unify" them.
- The core adds **no count-up**: `CountAnimator.animateCount`
  stays the only count-up path.
- Overshoot discipline (unchanged from the skill): hero arrivals
  only, ≤ ~10% for utility overshoot, never on alpha/color, never
  on exits or text. Springs are the simulated-spring option under
  the same discipline; runtime springs (`animate*AsState` spring
  specs, physics integration, clocks) remain forbidden.

## Noise core (`Noise`)

`Noise.kt` — 2D/3D simplex noise (Gustavson, "Simplex noise
demystified", 2005; independent implementation written for this
repo, no third-party code copied) plus fractal Brownian motion
(fBm) over it. Same purity rules as `Motion`: stateless pure
functions of their inputs, no per-sample arrays, interpreter-safe
(no `ushr`, no reflection, no `java.*`).

| Function | Returns |
|---|---|
| `noise2(seed, x, y)` | 2D simplex noise at (x, y) |
| `noise3(seed, x, y, z)` | 3D simplex noise at (x, y, z) |
| `fbm2(seed, x, y, octaves, lacunarity, gain)` | normalized 2D fBm |
| `fbm3(seed, x, y, z, octaves, lacunarity, gain)` | normalized 3D fBm |

- **Ranges**: every output is hard-clamped to [-1, 1] after the
  published 70x / 32x scaling; dense sweeps land in about
  [-0.97, 0.99] with mean ≈ 0. fBm divides by the amplitude sum.
  Out-of-range fBm inputs clamp, never throw: octaves to 1..8,
  lacunarity to 1..8, gain to 0..1.
- **Determinism**: the 256-entry permutation table is never
  materialized; each lookup is
  `(hash01(seed, i mod 256) * 256).toInt()` over `SeededRandom`, so
  identical inputs give bit-identical outputs in any call order —
  chunk-invariant by construction.
- **Cost**: 6 hash lookups per 2D sample and 11 per 3D sample,
  times the octave count for fBm (each lookup is one mulberry32
  step). No per-sample allocation. Hot loops should build
  `permTable(seed)` once (256 hash lookups per frame) and use the
  table overloads — pure array reads per sample — because the
  interpreter stops code running over 2 seconds without a pause,
  and per-sample hashing blows that budget (`bg/flow-field` does
  exactly this).
- **Intended uses**: organic fields that evolve smoothly over a
  cue — sample `noise3` with phase on the z axis, or offset the
  coordinates by phase — plus card-scale jitter and textures.
  First consumer: the `bg/flow-field` card.
- **Honest limits**: the on-the-fly permutation is a
  pseudo-permutation (values may repeat), so the reference table's
  exact gradient distribution is not preserved; continuity, range
  and determinism are unaffected. Inputs are `Float`, so very
  large coordinates lose fractional precision. Seeds are
  uniformity inputs, not secrets.

## Liquid waves (`bg/liquid-waves`)

`LiquidWaves.kt` — layered sine-plus-noise surface waves over a
liquid level that rises to its target fraction with
`Motion.springSoft`, starting at `MIN_VISIBLE_FILL` of the target
so frame 0 is already composed. Pure function of
(params, layer, phase, x): chunk-invariant by construction, no
simulation state between frames.

- **Params**: `seed` (int), `level` 0..1, `layers` 1..4, `speed`
  0.1..3, `amplitude` 0..0.15 (canvas fraction). Typed ->
  legacy -> default, clamped identically in production
  validation and the resolver.
- **Cost**: at most 4 layers x 41 surface samples (`POINTS_PER_LAYER`)
  = 164 sine+noise evaluations per frame, 4 closed-path fills.
- **Limits**: the surface is one sine plus a simplex perturbation;
  no splash, foam, or fluid simulation. Layers share one level;
  per-layer fill differs only by the fixed `LAYER_FILL_STEP`.

## Parallax motes (`bg/parallax-motes`)

`ParallaxMotes.kt` — depth without 3D: 1-4 gradient ridge layers
whose sampling coordinates drift at per-layer speeds, plus
seeded ambient motes that slowly rise and sway. Layer offsets
and mote positions are closed-form functions of
(params, index, phase): motes wrap through a fractional cycle
with edge fading (no popping), layers wrap seamlessly through
the periodic shape, and frame 0 is fully composed.
Chunk-invariant by construction.

- **Params**: `seed` (int), `layers` 1..4, `motes` 0..100,
  `drift` 0..2, `speed` 0.1..3. Typed -> legacy -> default,
  clamped identically in production validation and the resolver.
- **Cost**: at most 4 layers x 41 surface samples plus 100 mote
  positions (hash lookups only) per frame — inside the same
  interpreter budget discipline as `bg/flow-field`.
- **Limits**: ridges are one sine plus one noise term; motes are
  soft discs with sinusoidal sway only (no physics, no blur
  beyond alpha).

## Generative pattern (`bg/generative-pattern`)

`GenerativePattern.kt` — moire, grid and halftone marks
evaluated at a quantized phase (`steps` discrete jumps per
beat), so the pattern advances in stepped jumps with a
stop-motion feel, never smooth drift. Every phase inside one
step renders identical pixels. Marks are low-alpha by design
(<= 0.18), composed behind text; frame 0 is already patterned.

- **Params**: `seed` 0..1000000, `mode` (`moire`|`grid`|
  `halftone`), `density` 0..40, `speed` 0.1..3, `steps` 1..24
  (default 12). Typed -> legacy -> default, clamped identically
  in validation, resolver, dispatch and model; non-finite
  legacy floats fall back to defaults; invalid modes fall back
  to the default mode in the resolver.
- **Cost**: at most `MAX_MARKS` (400) marks per frame — halftone
  worst case 20x20 dots; grid and moire stay under the cap.
- **Limits**: halftone radius follows one noise field (no
  image sampling); moire is two line families only.

## Metaballs (`bg/metaballs`)

`Metaballs.kt` — seeded blobs on periodic closed-form paths
(integer-cycle sinusoids, so phase 0 and 1 coincide exactly —
no seam pop), fused by a scalar influence field thresholded
with marching squares over a bounded 41x41 grid. Pure function
of (params, phase): chunk-invariant, frame 0 already fused.

- **Params**: `seed` 0..1000000, `balls` 0..8, `radius` 0..0.35,
  `speed` 0.1..3, `threshold` 0.05..2.5. Typed -> legacy ->
  default, clamped identically in validation, resolver,
  dispatch and model; non-finite legacy floats fall back to
  defaults; seed normalized in every route.
- **Cost**: 33x33 grid nodes x up to 8 balls = 8712 field
  evaluations per frame worst case (centers computed once per
  frame, not per node), contours capped at 4000 points —
  inside the interpreter budget by construction.
- **Limits**: the grid is coarse by design (33 points/axis);
  contours are polygonal at that resolution and the field is
  squared-inverse falloff only (no per-blob noise warp).

## Scope note

No existing card was migrated to this core in the task that
introduced it, and the golden gate (85 cards × phases
0.25/0.6/1.0) stayed green — proof of zero visual change.
Migration is future work, card by card, each guarded by goldens.
