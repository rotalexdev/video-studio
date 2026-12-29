# Preset contract v2 — absolute timing, typed data, registry metadata, production validation, exit/continuity

Contract v2 extends the card system without breaking it: existing
scripts (`on_text` + `|params:`), existing card signatures, and
existing renders keep working. `phase` keeps its exact formula
(first cue frame `1/duration`, last frame 1, 0 outside cues).
Intentional behavior changes in this batch (corrected list,
fix-batch §5): the chunk-boundary phase fix (§1), `flip-reveal`'s
absolute-timing flip window, the `fade-veil` exit crossfade,
`bar-rise` rendering a label when one is supplied, and
production validation now rejecting invalid scripts before any
render work (§4). Everything else is pixel-identical.

## 1. Timing: `CueTiming`

`render/cards/.../CueTiming.kt` — a pure data value computed once
per frame by `SceneRenderer.timingAt` and passed to dispatch
(`CardRegistry.Card(..., timing: CueTiming = CueTiming.Preview)`).
Only opt-in cards declare a `timing` parameter; all others are
untouched.

Fields: `phase` (legacy value, bit-identical), `frameIndex`,
`cueStartFrame`/`cueEndFrame` (original cue bounds, never
chunk-clipped), `fps` (from the plan; 30 today), `enterProgress`,
`exitProgress`, `continuityPhase`, `previousCardId`,
`nextCardId` (adjacent cues in scene order, null at edges).
Derived: `durationFrames`, `durationS`, `timeInCueS`
(`+1` convention, so `phase == timeInCueS / durationS` exactly),
`timeRemainingS`, `isFirstFrame`, `isLastFrame`.
`CueTiming.Preview` is the 30-frame/1s final-frame default used
by previews and direct card calls.

Seconds-family springs become usable in cards through timing,
e.g. `Motion.springAt(timing.timeInCueS, omega = 14f, zeta = 0.85f)`
— same absolute speed at any cue length. No existing card was
migrated to seconds timing in this batch (that would change
pixels); `transition/flip-reveal` reads `timing.durationS` for
one pixel-neutral decision (its flip window is the same absolute
0.15s–0.9s at any cue length, reproducing the legacy phase
fractions exactly at a 1s cue).

### Chunk-boundary fix

`FramePlanner` stores the original beat bounds on every
`FrameSpec` (`cueStartFrame`/`cueEndFrame`, -1 in legacy
serialized plans) and `FramesGenerator` emits those original
bounds, so a beat split by a 120-frame chunk boundary keeps its
unchunked phase instead of renormalizing inside the chunk.
New fields are emitted into generated sources only when
non-default, so beats inside one chunk generate byte-identical
source to before. Long beats crossing chunk boundaries animate
smoothly instead of restarting at the seam. Goldens are
unaffected (single-cue scenes).

Fix-batch §1 follow-up: every chunk file embeds the **full-scene**
cue list, so prev/next identity, continuity groups and the exit
crossfade are chunk-size invariant (previously they depended on
the cues present in the chunk slice). Chunking is now a pure
partitioning of frame indices; generated sources for multi-chunk
plans differ by the embedded context, renders do not.

## 2. Typed preset data

Scripts gain an optional per-beat `card_params` map of typed
values (domain sealed `CardParamValue`, discriminator `type`):

```yaml
card_params:
  percent: {type: int, value: 68}
  label: {type: text, value: "del sueldo registrado"}
```

Variants: `text`, `int`, `float`, `bool`, `texts`, `ints`,
`pairs` (list of `{label, value}` pairs). Legacy scripts without
the field parse unchanged; the legacy YAML reader maps the
canonical keys through.

`FrameSpec` and domain `SceneCue` carry the params through the
plan; generated sources embed a render-local mirror
(`R/CardParamValue.kt`). The mirror is a flat string-kind data
class rather than a sealed hierarchy because the pinned
interpreter cannot construct sealed subtypes from source-root
files — instances arrive as stand-ins that fail every `is`
check (probe-proven; pairs ride as parallel label/value lists
for the same reason). Kind strings match the domain
`@SerialName` discriminators exactly; a parity test pins them.
Generator escapes every emitted string with the existing
literal-escaping rules, and `params`/`continuityKey`/`fps`
lines are emitted only when non-default.

Dispatch precedence for migrated cards, exactly:

1. typed param if present,
2. legacy `|params:` override,
3. legacy `onText` heuristics (the pre-existing parsing,
   verbatim),
4. hardcoded default.

Resolution lives inline in the dispatch branches (calling
plain helper functions loses `String` results across the
interpreter boundary — see §6 smoke and the probe addendum);
the same logic also exists as tested pure resolvers in
`CardParamResolvers.kt` for JVM-side precedence tests. Keep
the two in sync when touching either.

## 3. Registry metadata and parameter schemas

Every engine `CardSpec` now carries: honest one-sentence
`description`; `suggestedDurationS` (1.5–4.0s, suggestion only);
`previewText` (realistic example `on_text` for text-consuming
cards, empty for text-free ones); `previewParams` examples for
schema cards; `overlaySafe` (true exactly for the 14 cards
whose dispatch honors `overlay`); `enterWindowS`/`exitWindowS`
(0 = legacy behavior); and `params: List<ParamSpec>` schemas
for migrated cards.

`ParamSpec(name, type, required, description, min, max,
allowedValues, itemMin, itemMax)`: for numeric types
`min`/`max` bound the value; for list types they bound the
**item count**, and `itemMin`/`itemMax` bound each item.

The render side mirrors only what frame rendering needs:
`CardRegistry.metadata: Map<String, CardMeta>` (enter/exit
windows Float, `overlaySafe`), parity-tested against the
engine specs.

### Migrated sample set (10 cards)

| Card | Schema | Duration bounds |
|---|---|---|
| `data/progress-ring` | `percent: INT 0..100`, `label: TEXT` | 1.0–6.0s |
| `data/bar-rise` | `values: INT_LIST` 2..5 items, each 0..1000; `label: TEXT` (rendered only when present) | 1.0–6.0s |
| `narrative/poll-chips` | `options: PAIRS` 2..4, `title: TEXT` | 1.0–10.0s |
| `text/keyword-pop` | `keyword: TEXT` (required when typed params are used), `context: TEXT` | 0.5–6.0s |
| `transition/flip-reveal` | `front: TEXT`, `back: TEXT` | 0.8–6.0s |
| `bg/flow-field` | `seed: INT 0..1000000`, `density: INT 0..100`, `scale: FLOAT 0.25..4`, `speed: FLOAT 0.1..3` | — |
| `bg/liquid-waves` | `seed: INT 0..1000000`, `level: FLOAT 0..1`, `layers: INT 1..4`, `speed: FLOAT 0.1..3`, `amplitude: FLOAT 0..0.15` | — |
| `bg/parallax-motes` | `seed: INT 0..1000000`, `layers: INT 1..4`, `motes: INT 0..100`, `drift: FLOAT 0..2`, `speed: FLOAT 0.1..3` | — |
| `bg/generative-pattern` | `seed: INT 0..1000000`, `mode: TEXT` enum (`moire`/`grid`/`halftone`), `density: INT 0..40`, `speed: FLOAT 0.1..3`, `steps: INT 1..24` | — |
| `bg/metaballs` | `seed: INT 0..1000000`, `balls: INT 0..8`, `radius: FLOAT 0..0.35`, `speed: FLOAT 0.1..3`, `threshold: FLOAT 0.05..2.5` | — |

All other cards keep empty schemas and full legacy tolerance.

## 4. Production validation

`RenderVideoService` plans and validates the whole script
**before** creating the package directory or lock file. Any
ERROR throws `IllegalArgumentException` listing every error;
nothing is written. WARNINGs are returned in
`RenderVideoOutcome.warnings` and embedded in
`render_report.json` as an additive `warnings` array.
The legacy `List<String>` validation API remains as an
errors-only wrapper over the structured
`ValidationIssue(beatId, message, severity)` results
(engine-side `CueValidator`). Every message names its beat
(`cue <beatId>: ...`).

ERROR checks: unknown main/stack card id; missing required
text (when no typed params are present); unknown typed param
key on a schema-declared card; typed param of the wrong
`ParamType`; numeric/item-count/item value outside schema
bounds; TEXT outside non-empty `allowedValues`; missing
required typed param **when the beat uses `card_params` at
all** (legacy beats never fail for this); cue duration outside
`[minDurationS, maxDurationS]` when set.

WARNING checks: unknown legacy `|params:` key — on
schema-declared cards and schema-less cards alike (reported,
tolerated; the known vocabulary is exactly the 44 keys dispatch
reads today); duration outside 0.5×–2× `suggestedDurationS`;
typed params present on a schema-less card (dispatch ignores
them — say so in the message); stack card that is not
`overlaySafe` (treated as opaque, as today).

## 5. Exit and continuity (opt-in)

Per-card windows come from the spec (`enterWindowS`,
`exitWindowS`, mirrored render-side). `enterProgress` =
`clamp01(timeInCueS / enterWindowS)` when a window is declared,
else the legacy `segment(phase, 0, 0.25)`. `exitProgress` =
`clamp01((timeInCueS − (durationS − exitWindowS)) / exitWindowS)`
when declared, else 0. A window longer than the cue simply
never reaches 1 — correct, not clamped away.

The dispatch entry wrapper uses `easeOutCubic(enterProgress)`
only for cards with `enterWindowS > 0`; every other card keeps
the exact legacy expression. Exit rendering: during a cue's
first `exitWindowS` seconds, the previous cue's main card is
drawn once more beneath the current one with alpha
`1 − clamp01(timeInCueS / previousExitWindowS)` — only when the
previous card declares an exit window. No previous card, no
window, or first cue ⇒ today's layer list exactly. Stack
layers never exit-render.

Continuity: beats may carry `continuity_key`. Consecutive
cues sharing a non-null key form a group;
`continuityPhase` spans the group (same `+1` convention).
Singleton/null key ⇒ `continuityPhase == phase`.

Proof set: `transition/fade-veil` declares
`exitWindowS = 0.3`; every other card keeps 0. Its own golden
(main-card render) is unchanged.

## 6. Interpreter smoke evidence

Rendered with the pinned binary (density 1, 270×480,
`--source-root` = card + domain sources), 0 errors /
0 warnings:

- Crossfade frame (fade-veil → typed progress-ring at frame 35):
  ring renders `42%` with typed label `TYPED RING`.
- Poll frame (typed title + pairs at frame 75): renders
  `where does it go?` with Delivery 68 / Food 32 bars.
- Mirror variants scene: all seven kinds round-trip
  (`text=[hello]`, `int=[42]`, `float=[1.5]`, `bool=[true]`,
  `texts=[[a, b, c]]`, `ints=[[7, 8, 9]]`, `pairs=2`,
  missing key → absent).

Scenes live in `spike/fastcompose-probe/PresetContractProbeScenes.kt`.

## 7. Migration guide for the next card

1. Add the schema to its engine `CardSpec`
   (`params`, ranges, descriptions; set duration bounds and a
   preview example while you are there).
2. Add `timing: CueTiming = CueTiming.Preview` to the composable
   only if the card can use absolute timing; keep `phase`
   semantics untouched otherwise.
3. In dispatch, resolve typed-first **inline** in the branch:
   read `cue.params[name]?.kind` with a `when` on the kind
   string, take the matching payload field (guard empty text),
   then fall through to the existing legacy expressions
   verbatim. Never route `String` results through plain helper
   functions — the interpreter degrades them (see §6); the
   tested mirrors live in `CardParamResolvers.kt`.
4. Pin precedence with JVM tests (typed / legacy `|params:` /
   mixed / empty) against the resolver mirror, keep goldens
   green with zero golden changes, and run the smoke pattern
   above for any new generated-source shape.

## 8. Skill note (2026-12-21)

The `card-3d-motion` skill is **global-only**: it lives in the
owner's opencode global skills directory and loads only when a
3D/motion card task needs it. The copy that previously lived in
this repository under `skills/card-3d-motion/` was deleted by
owner decision (2026-12-20, shipped in PR #159) and must not be
restored or vendored here.
