# Card 3D architecture (video-studio render cards)

## Coordinate model

- Canvas is X right, Y down, Z toward the viewer. `graphicsLayer` rotationX/Y/Z are degrees; the layer is drawn after measure, so transforms never change layout size.
- `cameraDistance` is the focal distance in px. Set it inside the `graphicsLayer` lambda as `12.dp.toPx()` (Density receiver in scope). Smaller = stronger perspective distortion; default (no distance) collapses rotation into a shear. 12dp is the empirically converged value for playing-card-sized layers; keep it for every 3D layer so cards share one camera.
- Painter's algorithm: draw/decompose back-to-front. `translationZ` only orders drawing and scales apparent size implicitly through perspective when combined with rotation; explicit scale compensation (front larger, back smaller) sells depth more reliably at our sizes.

## Flip math

- Angle is pure phase math: `Anim.flipAngle(phase, start, end) = 180 * eased(segment)`.
- Front face shows while `Anim.facingFront(angle)` (normalized angle ≤ 90° or ≥ 270°).
- Back face gets its own layer with `rotationY = 180f` relative counter-rotation so content reads unmirrored at 180°.
- The 90° edge-on frame is never a resting state: schedule flips so phase 0 and 1 are face-on, and verifications render 0.25/0.5/0.75 to prove no mirrored text at quarter turns.

## Depth techniques (pick one per card)

- Tilt: rotateX/rotationY ≤ 12° on a bordered panel; text stays legible.
- Extrude: N offset copies behind the front text, offset and alpha decay with layer index; front copy full opacity accent.
- Stack fan: layers offset in Y with decreasing scale and increasing rotationX; top layer carries content.
- Parallax: near layer translates more than far layer for the same phase segment.

## Motion rules (from motion-design skills, adapted)

- Every move has one job: reveal, relate, or change state. No job, no move.
- Pose first: phases 0 and 1 must be good still compositions; mid-frames are trips between poses.
- Entrances decelerate (easeOutCubic via `Anim.eased`); exits accelerate; continuous sweeps (wipe, ticker, drift) may be linear segment.
- Stagger groups with segment windows of 0.15–0.3, offset 0.1–0.2 per layer; never move everything at once.
- Multi-element choreography: declare it as beat-timeline DSL tracks (`R/Timeline.kt`, `docs/beat-timeline-dsl.md`) sampled in a pure `<card>Choreography(phase)` function returning named values; pin values with a snapshot test (phases 0..1 step 0.1, tolerance 1e-6) before rewriting a card onto tracks, and keep goldens unchanged. Curves are chosen per track (easing, spring presets, anticipation dip on hero position/scale only, settle as `SPRING_SETTLE`/`EASE_SETTLE`); phase windows and seconds windows (`CueTiming`) never mix in one timeline; the DSL never counts (`CountAnimator` only).
- One hero 3D move per card. Secondary elements ride along with smaller transforms.
- Frozen final frame must be complete: at phase 1 every card reads correctly as a still (reduced-motion equivalent is phase 1).

## Anti-patterns (reject in review)

- Clocks, `rememberInfiniteTransition`, `animateFloatAsState` (including spring specs), or physics integration inside cards (breaks deterministic frame rendering). Closed-form phase springs (`Motion.springPhase`/`springAt`) are the approved simulation: a pure function of phase, no clock, no integration.
- Scaling via layout modifiers (`size`, `fillMaxWidth(fraction)`) to fake depth inside scroll columns (measure-crash lineage).
- Rotation on text faces beyond ±35° outside a flip midpoint.
- Camera distance in raw px, or different distances per layer in one card.
- Mirrored back-face text, or content swap at any angle other than 90°.
- Magic-number transforms scattered inline: name segment bounds or accept a baselined literal per module precedent.

## Verification protocol

1. Pure math first: add/extend Anim helpers + JVM tests (CardTextAnimTest pattern) and observe them green in CI.
2. Scratch previews via fast-compose (`code` + virtual path inside render/cards), render phases 0.25/0.5/0.75/1 for the new card, inspect every frame: no mirroring, no clipped words, no empty slots.
3. Note fast-compose stand-in limits: `String.toDoubleOrNull` has no binding there, so `CountAnimator.animateCount` previews show only the suffix — judge count-up cards by JVM tests and real runtime, not the preview glyph.
4. Register spec+id+dispatch+counts, then lint pass: fix code first, union baselines from CI logs last, never hand-guess baseline lines.
