# Beat-timeline DSL — declared tracks over the motion core

The DSL (`render/cards/.../Timeline.kt`) declares a card's
choreography once as immutable tracks and samples it as a pure
function of cue phase — or of `CueTiming` when windows are in
seconds. No clocks, no carried state: the same declaration at
the same phase always returns the same values. Every curve
delegates to `Anim`/`Motion`; the DSL implements no curve
itself. `CountAnimator` stays the only count-up path — the DSL
never counts.

## API

```kotlin
internal enum class CurveKind {
    LINEAR, EASE_OUT_CUBIC, EASE_IN_CUBIC, EASE_IN_OUT_CUBIC,
    EASE_OUT_BACK, EASE_SOFT_OUT, EASE_OVERSHOOT, EASE_SETTLE,
    SPRING_MORPH, SPRING_SOFT, SPRING_SNAP, SPRING_SETTLE,
}

internal data class Track(
    val name: String,
    val from: Float,
    val to: Float,
    val start: Float,             // window start (phase 0..1, or seconds)
    val end: Float,               // window end, > start
    val curve: CurveKind = CurveKind.EASE_OUT_CUBIC,
    val anticipate: Float = 0f,   // dip depth as fraction of (to - from), 0..0.5
    val springOmegaT: Float = 0f, // > 0 overrides the SPRING_* preset (with springZeta)
    val springZeta: Float = 0f,
)

internal data class BeatTimeline(val tracks: List<Track>) {
    fun sample(phase: Float): TimelineSample
    fun sample(timing: CueTiming): TimelineSample
}

internal fun timeline(vararg tracks: Track): BeatTimeline
internal fun track(name, from, to, start, end, curve = EASE_OUT_CUBIC, anticipate = 0f): Track
internal fun staggerTracks(namePrefix, count, from, to, start, end, span, curve = EASE_OUT_CUBIC): List<Track>
```

`sample["name"]` returns the from/to-mapped value (anticipation
applied) and throws on an unknown name — fail loud, never a
default. `sample.progress("name")` returns the eased window
progress before from/to mapping and without the anticipation
dip.

Phase mode and seconds mode are never mixed in one timeline:
the `sample` overload decides how windows are read. Sampling a
seconds timeline (window end > 1) by phase throws with the
track name; sampling by phase outside 0..1 never throws (the
segment math clamps).

## Curve semantics

For a track at phase `p`: `local = Motion.segment(p, start,
end)` (0 before the window, 1 after it — values hold `from`/`to`
outside), then `local` is eased by curve kind, delegating
exactly:

| CurveKind | Delegates to |
|---|---|
| LINEAR | `local` |
| EASE_OUT_CUBIC / EASE_IN_CUBIC / EASE_IN_OUT_CUBIC / EASE_OUT_BACK | `Anim.easeOutCubic` / `easeInCubic` / `easeInOutCubic` / `easeOutBack` |
| EASE_SOFT_OUT / EASE_OVERSHOOT / EASE_SETTLE | `Motion.easeSoftOut` / `easeOvershoot` / `easeSettle` |
| SPRING_MORPH / SOFT / SNAP / SETTLE | `Motion.springMorph` / `springSoft` / `springSnap` / `springSettle` |

When `springOmegaT > 0`, both spring parameters are overridden
as a pair: phase mode evaluates
`Motion.springPhase(local, springOmegaT, springZeta)` (so set
`springZeta` too — the default 0 is undamped); seconds mode
evaluates `Motion.springAt(localSeconds, springOmegaT,
springZeta)`.

### Anticipation and settle discipline

With `anticipate > 0`, the first 25% of the window dips
opposite the travel direction:
`dip = -anticipate * sin(PI * min(local / 0.25, 1))` for
`local < 0.25`, else 0, and
`value = from + (to - from) * (eased + dip)`. Endpoints are
unchanged (dip is 0 at local 0 and 0.25). Anticipation is for
position/scale of hero elements only — never alpha, color, or
text, the same discipline as overshoot curves.

Settle is not a separate mechanism: it is `SPRING_SETTLE` /
`EASE_SETTLE` chosen as the curve.

### Seconds windows via CueTiming

`sample(timing)` reads windows as seconds from cue start:
`local = segment(timing.timeInCueS, start, end)` with the same
curve and anticipation rules. Spring kinds use the seconds
family `Motion.springAt(localSeconds, omega, zeta)` with
`localSeconds` clamped to the window, **normalized by
`springAt(windowDuration, omega, zeta)`** so every seconds
spring reaches its settled value at window end and holds it
after (raw `springAt` would freeze short windows below `to` —
fix-batch §3). Preset pairs: MORPH 14/0.85, SOFT 10/0.70,
SNAP≈FAST 22/0.90, SETTLE≈CAM 6/1.00 (`springOmegaT > 0`
overrides omega, with `springZeta` as the paired zeta). Phase
mode springs are not normalized (bit-identical to batch 1). A
window past cue end simply never completes; `progress` reports
the partial value.

### Stagger

`staggerTracks` item *i* gets window
`[start + (end-start)*w0, start + (end-start)*w1]` where
`[w0, w1]` is the `Motion.staggerPhase` raw window for
(i, count, span) — same math, same span clamp (0.01..1) — named
`"$namePrefix.$i"`. The DSL applies the curve itself; it never
routes through the pre-eased `Anim.staggered`. `count <= 0`
throws like the rest of declaration validation (fix-batch §5).

## Validation (all fail loud, track name in the message)

- blank track name;
- `end <= start`;
- `start < 0`;
- `anticipate` outside 0..0.5;
- `springOmegaT < 0` or `springZeta < 0`;
- duplicate track names in one timeline;
- blank stagger name prefix;
- phase-mode sampling of a track with `end > 1` (seconds
  timeline sampled by phase).

## Worked examples (the rewritten proof set)

Each card first extracted its choreography into a pure
`<card>Choreography(phase, ...)` function pinned by
`ChoreographySnapshotTest` (phases 0, 0.1, …, 1.0, tolerance
1e-6) against the pre-DSL `Anim` math; the function body was
then swapped to the DSL and the snapshot passed unchanged.
Goldens did not move.

**`data/bar-rise`** — bars rise simultaneously, so the stagger
uses `span = 1`: every bar gets the full [0, 1] window with
`EASE_OUT_CUBIC`, reproducing the old
`value * Anim.easeOutCubic(phase)` heights exactly.

**`narrative/checklist`** — one declared track per row,
`check.i` over `[i*0.2, i*0.2+0.35]` with `EASE_OUT_CUBIC` —
the curve the current code already eased with (switching to a
settle curve would have changed pixels, which this deliverable
forbids). The check/coordinate math downstream of `check`
stays in the card body, outside the DSL.

**`emphasis/back-pop`** — hero `pop` and `scale` (0.7→1.0)
tracks over [0.1, 0.7] with `EASE_OUT_BACK`, the DSL curve
matching the overshoot the card already used (a `SPRING_SNAP`
would have changed the pop curve and the pixels); `wordAlpha`
and `subAlpha` are `LINEAR` segment fades over [0, 0.35] and
[0.45, 0.85]. Overshoot stays on scale/position only.

## Recorded decisions

- **Spring-settle vector tolerance.** The spec's §5.4 vector
  expects `SPRING_SETTLE` within 0.002 of 1 at phase 1, but the
  mandated delegation target `Motion.springSettle`
  (omegaT 8, zeta 1.0) evaluates to 0.99698 there. Delegation
  wins (never re-implement a curve); the test pins the preset
  value at 1e-4 and asserts settled-to within 0.005.
- **`TimelineSample` carries a second map.** Progress (eased,
  pre-mapping, dip-free) cannot be derived from the sampled
  values when `from == to` or anticipation dips, so the sample
  stores progresses beside values. The public surface
  (`get`/`progress`) is exactly as specified.
- **Phase-window validation at sample time.** One `Track` type
  serves both modes, so `end > 1` cannot throw at declaration
  (seconds tracks need it); phase sampling throws instead.
