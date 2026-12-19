# fast-compose API probe — verdicts (pinned 0.3.0)

Empirical record of what the pinned `fast-compose` interpreter
(0.3.0, Jetpack Compose 1.12.2) actually does with the APIs this
project uses, from running the probe scenes in
`spike/fastcompose-probe/ProbeScenes.kt` (68 previews) and visually
inspecting every rendered PNG. This repo-binary result is
authoritative for this pin; external notes that conflict with it
lost (see `drawPoints` and `Modifier.blur` below).

**Date:** 2026-12-18 · **Binary:** fast-compose 0.3.0 · **Compose:** 1.12.2

Reproduce:

```bash
fast-compose render spike/fastcompose-probe/ProbeScenes.kt \
  -o spike/fastcompose-probe/out --density 2 --size 270x480 \
  --wait 0 --source-root spike --json
```

Verdict legend: **works** = drawing matches intent; **stand-in** =
warning in JSON and drawing missing/wrong/default; **fails** =
error in JSON and scene blank/broken; **draws-wrong** = no
warning, but drawing visibly wrong.

| Preview | Verdict | Warnings/errors | Evidence | Fallback |
|---|---|---|---|---|
| ProbeDrawPathCubic | works | 0 | Pink cubic S-curve, round caps | — |
| ProbeDrawArc | works | 0 | Stroked ellipse + filled ~220° pie | — |
| ProbeRadialGradient | works | 0 | Radial pink-to-dark centre circle | — |
| ProbeVerticalGradient | works | 0 | Accent→Muted→Ink vertical rect | — |
| ProbeClipRectDrawWithContent | stand-in-warning | 1 | Blank below label; clipRect warning, content not drawn | Composable-level clip (`Modifier.clip` / `graphicsLayer(shape, clip = true)`) or filled-Path masks |
| ProbeGraphicsLayerBasic | works | 0 | Translucent, shifted, scaled `MOVED` box | — |
| ProbeAnnotatedSpan | works | 0 | `ACCENT` pink/extra-bold within plain text | — |
| ProbeBorderShapes | works | 0 | Circle border + rounded-rect border | — |
| ProbeDrawRoundRect | works | 0 | Filled pink rounded rect, white stroke edge | — |
| ProbeDrawOval | works | 0 | Filled oval + smaller stroked oval | — |
| ProbeDrawPoints | fails | 2 | Blank; drawPoints error + PointMode warning | `drawLine`/`drawCircle` per point, or a `Path` |
| ProbeStrokeCapJoin | draws-wrong | 0 | Round caps present, but apex sharp/pointed — no round join; no warning | Draw a circle at the apex manually; do not rely on round join in previews (golden locks interpreter output) |
| ProbeDashPathEffect | works | 0 | Pink dashed horizontal line | — |
| ProbeCornerPathEffect | works | 0 | White chevron with rounded apex | — |
| ProbePathMeasure | stand-in-warning | 1 | Only small white dot; segment/path missing; PathMeasure warning | Manual polyline arc length (`partialPath` in `PathProgress.kt`, already in production) |
| ProbePathAddArc | works | 0 | Pink ~300° elliptical arc | — |
| ProbePathUnionOp | works | 0 | Merged double-oval pink blob | — |
| ProbeTranslateScope | works | 0 | Translated pink circle offset from white origin dot | — |
| ProbeRotatePivot | works | 0 | Pink rect rotated ~35° about centre | — |
| ProbeScaleUniform | works | 0 | Enlarged centred pink circle | — |
| ProbeScaleNonUniform | stand-in-warning | 2 | Perfect circle, no XY stretch; unknown scaleX/scaleY warnings | Non-uniform scale via `graphicsLayer` `scaleX`/`scaleY` |
| ProbeWithTransform | stand-in-warning | 1 | Blank; withTransform warning, roundRect absent | `translate`/`rotate`/uniform `scale` scopes, or `graphicsLayer` transforms |
| ProbeClipPathCircle | stand-in-warning | 1 | Blank; clipPath warning | `Modifier.clip(CircleShape)` or `graphicsLayer(shape, clip = true)` |
| ProbeClipRectDifference | stand-in-warning | 2 | Blank; clipRect/ClipOp warnings, no holed frame | Filled-Path masks / layered composable clips (no clipRect hole) |
| ProbeInsetScope | works | 0 | Pink rect inset with margins | — |
| ProbeLinearGradientAngled | works | 0 | Diagonal pink→white gradient rect | — |
| ProbeSweepGradient | works | 0 | Sweep-gradient pink/ink/muted circle | — |
| ProbeBlendMultiply | works | 0 | Purple-grey overlap, darkened second circle | — |
| ProbeBlendScreen | works | 0 | Cream overlap, green + pink circles | — |
| ProbeBlendClear | works | 0 | Dark/transparent circular hole in pink rect | — |
| ProbeDrawRectAlpha | works | 0 | Translucent mauve rect + pale alpha circle | — |
| ProbeDrawTextMeasurer | stand-in-warning | 1 | `CANVAS` present, white underline bar missing; `toFloat` warning | Avoid the stand-in `Int.toFloat()`; build the Float arithmetically (e.g. `width * 1f`) |
| ProbeMeasureWidth | draws-wrong | 0 | Bar overflows off right edge through wrapped 2-line text; no warning | Clamp measured widths to canvas width; force single-line (`maxLines = 1`, `softWrap = false`) when width drives layout |
| ProbeDrawTextLayoutResult | works | 0 | Pink bold `LAYOUT` | — |
| ProbeLetterSpacing | works | 0 | Spaced pink `WIDE` vs tight white, bars match widths | — |
| ProbeFontWeightsDrawText | draws-wrong | 0 | Weights distinct but wrapped lines overlap/garble; no warning | One weight per scene / constrained width — interpreter wraps and overlaps; golden locks preview output, JVM renders correctly |
| ProbeMaxLinesEllipsis | works | 0 | `ONE LINE O...` single line | — |
| ProbeFontFamiliesDrawText | draws-wrong | 0 | Mono/serif/sans distinct; cursive falls back to sans, lines overlap | Same overlap caveat as font weights; `Cursive` falls back to sans — do not rely on cursive in previews |
| ProbeRotationXCamera | works | 0 | Trapezoid-tilted pink box, `TILTED` vertically compressed | — |
| ProbeModifierClip | works | 0 | Pink circle clip + muted rounded-rect clip | — |
| ProbeGraphicsLayerShapeClip | works | 0 | Pink circle clip with white square inset | — |
| ProbeShadowElevation | draws-wrong | 0 | Rounded pink `SHADOW` box, no visible shadow; no warning | Fake shadow: offset translucent rounded rect behind the surface |
| ProbeModifierShadow | draws-wrong | 0 | Pink `SHADOW` square, no visible shadow halo; no warning | Fake shadow: offset translucent rounded rect behind the surface |
| ProbeModifierBlur | works | 0 | `BLUR?` text heavily blurred in pink box | — |
| ProbeGraphicsLayerParams | works | 0 | Rotated ~24°, translucent, scaled `PARAMS` box | — |
| ProbeDrawBehind | works | 0 | Pink circle behind `BEHIND` text | — |
| ProbeDrawWithCache | works | 0 | Pink cached circle behind `CACHED` text | — |
| ProbeLambdaParam | works | 0 | Pink circle r≈90 from lambda | — |
| ProbeDataClassDestructure | works | 0 | Concentric pink/white circles at (150,150) | — |
| ProbeEnumWhen | works | 0 | Pink square — SQUARE branch | — |
| ProbeSealedWhen | works | 0 | White square — Square branch | — |
| ProbeExtensionFn | works | 0 | Pink circle r=80 via `times2()` | — |
| ProbeDefaultParams | works | 0 | Pink circle r=60 default | — |
| ProbeVararg | works | 0 | Pink circle r=90 (vararg sum) | — |
| ProbeListOps | works | 0 | Pink bar width ≈360 from map/filter/sumOf | — |
| ProbeMathFns | stand-in-warning | 1 | Giant overflowing blobs ≫ clamped r=120; hypot warning | `sqrt(x*x + y*y)` instead of `hypot` |
| ProbeFloatDoubleArith | works | 0 | Two equal circles, pink + white | — |
| ProbeStringTemplate | works | 0 | `val=42` + pink circle | — |
| ProbeStringFormat | works | 0 | `fmt=[3.1]` + pink circle | — |
| ProbeKotlinRandomSeeded | works | 0 | Row of 8 varying pink/white circles | — |
| ProbeMultiFileRef | stand-in-warning | 1 | Giant pink circle filling canvas width; helperDotRadius warning | Production Gradle source-root path is proven by acceptance; standalone spike cannot resolve sibling files — do not rely on standalone multi-file previews |
| ProbeTopLevelVal | works | 0 | White circle r≈66 | — |
| ProbeObjectSingleton | works | 0 | Pink circle r≈55 | — |
| ProbeCompanionObject | works | 0 | White circle r≈70 | — |
| ProbeToDoubleOrNullChain | stand-in-warning | 1 | `parsed=` blank, giant pink circle r≈200 over tiny white dot; warning | Manual digit-fold parse if preview truth is needed; otherwise accept suffix-only previews (JVM tests are truth), never "fix" card code for this |
| ProbePainterResource | fails | 1 | Broken-image X placeholder box; painterResource error | Draw vector shapes in `Canvas` instead of `painterResource` |
| ProbeCustomFont | fails | 1 | `CustomFont` rendered in default fallback font despite Font error | Stick to built-in `FontFamily` values |
| ProbeImageFromFile | works | 0 | Muted circle + `file image n/a` text as coded | — |

## Surprises and consequences for this codebase

- `Modifier.blur` **works** in this pin (text visibly blurred),
  contradicting an older external note. Repo binary wins.
- `String.format` **works** (`fmt=[3.1]`).
- Silent wrongs with **no warning**: `StrokeJoin.Round` apex stays
  sharp; both shadow APIs show no shadow at all; font-weight and
  font-family `drawText` lines overlap/garble (and `Cursive` falls
  back to sans); a measured-width bar can overflow the right edge
  through wrapped text. Never trust absence of warning as proof.
- Stand-ins can render **giant** geometry, not just defaults:
  `hypot` and the `toDoubleOrNull` chain produce canvas-filling
  circles despite `coerceIn` clamps; the multi-file helper
  stand-in likewise draws a width-filling circle.
- `drawText` in this Compose version must use the measurer
  overload `drawText(measurer, text, topLeft, style = ...)` (and
  `maxLines`/`overflow`/`softWrap` on that overload).
  `drawText(layoutResult, ...)` positional and named
  `textLayoutResult=` forms fail or stand in.
- `ProbeDrawTextMeasurer`: the `drawText` text itself works; only
  the underline bar coded with the stand-in `toFloat` line is
  missing.
- `ProbeWithTransform` is blank like `clipRect`/`clipPath`
  (`withTransform` has no binding), beyond the clip facts.
- `TextDrawStyle` does not exist in this Compose version (recorded,
  not re-probed as a scene — no workarounds retried; outline-to-fill
  was already reworked in `2d4f2ec`).
- `ProbeCustomFont` is not blank — readable fallback-font text;
  `ProbePainterResource` shows an X placeholder box rather than
  blank. Both are `fails` rows (error in JSON).
- Multi-file: the standalone spike renders the sibling-file
  helper as a stand-in even with `--source-root`. Production
  multi-file rendering is proven by the acceptance/engine path
  (Gradle-bundled card sources), so record that nuance rather
  than claiming the standalone spike works.
- `String.toDoubleOrNull` is a stand-in in the interpreter: count/
  gauge goldens lock interpreter output (bare `%`), not JVM
  truth. Do not "fix" card code for this; JVM tests remain the
  source of truth for count-up behavior.

Known-good set the cards rely on (verified above): `drawPath`
cubic/stroke, `drawArc`, gradients (radial/vertical/angled/sweep),
`drawText` TextMeasurer overload, `graphicsLayer`
rotationX/Y + cameraDistance / non-uniform scale / translation /
alpha, `Modifier.clip`, `graphicsLayer(shape, clip = true)`,
`BlendMode.Screen` (and Multiply/Clear), `translate`, uniform
`DrawScope.scale`, `inset`, `drawRoundRect`, dash/corner path
effects, path arc/union ops.

Known-broken set to avoid in preview-rendered code: `drawPoints`,
`clipRect`/`clipPath`/`withTransform` drawscope scopes,
`PathMeasure`, non-uniform `scale(scaleX, scaleY)` in DrawScope,
`shadow` elevation rendering (silent), `painterResource`, custom
`Font` resources, `String.toDoubleOrNull`, `kotlin.math.hypot`.

## Step 6 addendum — Motion interpreter smoke (2026-12-19)

Rendering `spike/fastcompose-probe/MotionProbeScenes.kt` (spring
dots per preset, all 31 easing curves, 200 `SeededRandom(42)`
points) through the same pinned binary found one new verdict and
confirmed the rest:

- **`ushr` has no binding on `Int` or `Long`** (stand-in warning;
  on `Int` it also errors: "Expected a number, found Int.ushr").
  The first `SeededRandom` draft used `Long.ushr` in its seed
  fold and rendered blank. `Long.shr`, `Long.and`, and `Long`
  division **do** have bindings (no warnings).
- Workaround adopted in `SeededRandom`: hold the mulberry32 state
  in a `Long` masked to 32 bits and use `shr` instead of `ushr`.
  Outputs are bit-identical to the `Int` formulation (pinned by
  the §5.6 seed vectors in `SeededRandomTest`).
- After the workaround, the smoke render exits 0 with **0
  errors / 0 warnings** attributable to `Motion`/`SeededRandom`;
  spring dots visibly overshoot the target line (snap preset),
  bounce curves touch down three times, elastic curves oscillate
  with decaying amplitude, and the seeded-points PNG is
  byte-identical across consecutive renders (sha256 equal).
