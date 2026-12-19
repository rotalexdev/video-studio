# fast-compose API probe spike

68 `@Preview` scenes (`ProbeScenes.kt` + `ProbeHelper.kt`) probing
the pinned fast-compose 0.3.0 interpreter API surface.
Verdicts per preview below (durable record: `docs/fastcompose-api-probe.md`).

Binary: fast-compose 0.3.0, Compose 1.12.2, probed 2026-12-18.
Legend: works / stand-in-warning / fails / draws-wrong. "Warnings/errors"
counts JSON problems attributed to the scene (13 warnings + 3 errors
total; render exit code is 1 because of the intentional fails rows).


Reproduce:

```bash
fast-compose render spike/fastcompose-probe/ProbeScenes.kt \
  -o spike/fastcompose-probe/out --density 2 --size 270x480 \
  --wait 0 --source-root spike --json
```

`out/` is gitignored (the repo-wide `out/` rule covers it); do
not commit rendered probe PNGs.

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

Motion interpreter smoke scenes: `MotionProbeScenes.kt` (see Step 6 addendum in `docs/fastcompose-api-probe.md`).
