# Pure motion core (`Motion` / `SeededRandom`)

Hand-written, dependency-free Kotlin in `:render:cards`
(`render/cards/src/commonMain/kotlin/com/rotalex/videostudio/render/Motion.kt`
and `SeededRandom.kt`), interpreted from source by fast-compose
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

## Scope note

No existing card was migrated to this core in the task that
introduced it, and the golden gate (85 cards × phases
0.25/0.6/1.0) stayed green — proof of zero visual change.
Migration is future work, card by card, each guarded by goldens.
