# Motion system for phase-driven cards

Distilled from public motion-design skills (novincode/creator-skills, SkillMedev
motion-design-principles, iart-ai animation-principles, richtabor agent-skills),
translated to this renderer's deterministic rules. Our renderer is frame-exact:
every value is a pure function of cue-local phase. No clocks, no physics
integration, no interruptibility concerns — springs are simulated, never run.

## Easing by role (Anim)

| Role | Curve | Use |
|---|---|---|
| Arrival / entrance | `easeOutCubic` (via `eased`) | Elements entering, heroes landing |
| Exit | `easeInCubic` | Elements leaving (rare in cards: wipe-outs) |
| Move A→B on screen | `easeInOutCubic` | Reposition, morph-ish travel, flip settle |
| Hero pop only | `easeOutBack` | One overshoot ≤ ~10% on the signature move |
| Continuous sweep | linear `segment` | Wipes, tickers, marquees, route draws |

Rules: never ease-in an entrance (reads floaty), never ease-out an exit,
never drive alpha/color with `easeOutBack` (overshoot leaves the valid range),
never ship linear for a discrete event.

## Stagger

- Use `Anim.staggered(phase, index, count, span)`: windows of `span`
  (default 0.55) spread so the last item lands exactly at phase 1.
- Front-load groups: hero first, support follows. Uniform metronome stagger
  is a cheap tell.
- Total group reveal should finish by ~0.85 of the cue so the final pose holds.

## Path drawing

- `partialPath(points, progress)` returns the covered sub-path of a polyline
  (whole segments + partial final segment); `DrawPathProgress` draws it in a
  Canvas with normalized points. Use for routes, underlines, arrows, checks.
- Round caps everywhere; pin/marker appears only after progress passes its
  segment (segment-gated, e.g. pin-in at 0.8–1.0).

## Spring decision (adapted)

- Springs exist to be interruptible; our frames are rendered offline, so we
  never integrate physics. `easeOutBack` remains the capped-overshoot
  utility curve (scale overshoot ≤ 10% on hero arrivals, 0% on utilities
  and text); `Motion` springs (`springPhase` presets / `springAt`) are the
  simulated-spring option — a closed-form step response sampled by phase
  under the same hero-only discipline (never alpha/color, exits, or text).
- Damping character maps to overshoot amount, not a spring constant: more
  overshoot = more playful; corporate = easeOutCubic only.

## Cheap-tells checklist (crit pass)

1. Everything moves at once on one curve → stage by role (hero/support/bg).
2. Fade-only entrance → give it direction, a mask, or a cut (phase jump).
3. Uniform stagger → front-load or hero-first.
4. Constant gentle float on all layers → stillness plus decisive moves.
5. Overshoot on everything → hero only, ≤ 10%.
6. No hold at the end → final pose must hold from ~0.85 to 1.0 readable.
7. Typewriter/per-letter fly-ins on sentences → per-word or per-line reveals.
8. Default shadows/glows left as-is → build the depth cue (offset copy, ramp).
9. Straight-line travel for organic subjects → arc the path (quadratic bezier).
10. Template transitions (stacked wipes, spins) → motivated by the concept, or cut.

## 10-second self-crit (per card)

1. Eye lands on the hero first? 2. Every move has a one-line job? 3. One
signature move? 4. Hold at the end? 5. Any template-pack move? 6. Still
intentional muted and frozen at 0.25 / 0.5 / 0.75 / 1.0?

## Reduced motion

Phase 1 is the reduced-motion frame: every card must read complete and correct
at phase 1 with no motion implied. Spatial travel collapses to final poses;
nothing essential lives only mid-animation.
