---
name: card-3d-motion
description: "Trigger: 3d, 2.5d, perspective, tilt, flip, depth, parallax, extrude, motion card. Build strict phase-driven 2.5D cards for the registry."
license: Apache-2.0
metadata:
  author: "rotalexdev"
  version: "1.0"
---

# Card 3D Motion

## Activation Contract

Load when adding or modifying any render card that uses perspective, rotationX/Y/Z, translationZ, flip, tilt, parallax, extrusion, or stacked depth. Load also for motion review of an existing card.

## Hard Rules

- Phase only: every transform is a pure function of cue-local phase via `Anim.segment`/`eased`/`clamp01`. Never use clocks, infinite animations, or runtime springs (`animate*AsState` spring specs, physics integration); closed-form phase springs from `Motion.springPhase`/`springAt` are the approved simulation. Opt-in cards may also read `CueTiming` (absolute duration/fps/time-in-cue/remaining, enter/exit progress, continuity) — still pure values, still no clocks; `phase` semantics are unchanged.
- Measure fixed: card root stays 270x480dp. 3D is draw-only via `graphicsLayer`. Never scale or rotate via layout size, `BoxWithConstraints`, or `fillMaxSize` inside scroll parents.
- Camera: set `cameraDistance = 12.dp.toPx()` inside the `graphicsLayer` lambda. Never hardcode px. Tilt stays within ±12°; flip progresses 0→180° with the back face counter-rotated 180°.
- Facing: swap faces at 90° (`Anim.facingFront`). Mirrored text on any frame is a defect.
- Legibility: text-bearing faces stay within ±35° except the flip midpoint; extruded back layers decay in alpha with depth; front face is always full opacity.
- Palette only: read `CardPalette` roles; clip overflow with `clipToBounds()`; draw back-to-front (painter's order).
- Curves: entrances ease out (`Anim.eased`); stagger with segment windows 0.15–0.3 wide offset per layer; linear only for continuous sweeps (wipe, ticker). Multi-element choreography is declared as beat-timeline DSL tracks (`Timeline.kt`, see `docs/beat-timeline-dsl.md`) — the preferred shape for new and rewritten cards; the DSL delegates every curve to `Anim`/`Motion` and supports anticipation (hero position/scale only, never alpha/color/text) and settle as curve choices. `CountAnimator` stays the only count-up path.
- Register everything in the same change: render id, engine `CardSpec` (description, suggested duration, preview example, `overlaySafe`, enter/exit windows, and a parameter schema for typed cards), dispatch branch, render metadata entry, and both count/parity tests.
- Verify visually: render phases 0 / 0.25 / 0.5 / 0.75 / 1 with fast-compose before merging. A frozen mid-frame must read as a good composition.

## Decision Gates

| Need | Technique |
|---|---|
| Reveal an opposite face | Flip on Y axis (X for vertical reveals) |
| Depth without rotation | `translationZ` steps + scale compensation |
| Object thickness | Extruded offset copies, alpha decays with z |
| Parallax hierarchy | Layers translate at different rates by depth |
| Brand moment | Exactly one hero 3D move per card; everything else still |

## Execution Steps

1. Read `references/architecture.md` before writing code.
2. Extract pure phase math into `Anim` and add JVM tests first (RED observed in CI).
3. Build the card from `assets/card-template.kt` shape, using `Card3D.kt` primitives.
4. Register id, spec, dispatch, and updated counts in the same change.
5. Render phases 0 / 0.25 / 0.5 / 0.75 / 1 via fast-compose scratch previews; fix composition defects, not lint first.
6. Push, then fix lint from CI logs only: union baselines with reported (line, col, source); never guess entries blind.

## Output Contract

Return: card ids added, primitive used per card, phases rendered and inspected, Anim helpers + tests added, baseline files touched, CI status.

## References

- `references/architecture.md` — depth model, facing math, ranges, anti-patterns.
- `references/motion-system.md` — easing roles, stagger, path-draw, cheap-tells crit.
- `assets/card-template.kt` — minimal strict card skeleton.
