# Batch 10: bg/generative-pattern (idea 8) then bg/metaballs (idea 9)

Branch A: create from `origin/main` per PR; B rebases on A. Lane: `render/cards/` + card docs, with bounded exception (owner-approved again 2026-12-26): append-only entry in `core/engine/.../render/CardSpecs.kt` + count asserts in engine `CardRegistryTest`. Never `ChunkResume`/`RenderLock`/`RenderVideoService`, pipeline logic, `bench/`, `cli/`, `studio/`, core engine audio. Test runner = CI (no local Gradle per owner); light ktlint/detekt CLI on changed/new files only; goldens generated in CI via temporary workflow (deleted before squash), same proven method as batches 4/9.

## Specs

S1: PR A `bg/generative-pattern`: animated moire/grid/halftone background with quantized time (phase quantized to N steps per beat, stepped jumps never smooth drift), palette-driven, low contrast behind text (alpha bounded).

S2: Typed params from birth: `seed`, `mode` enum (`moire`|`grid`|`halftone`, allowedValues in ParamSpec), `density` (bounded), `speed`, `steps` (quantization steps per beat, bounded, default 12). Schema with ranges; legacy resolver clamped identically in schema+resolver+dispatch+model; edge tests both ends + invalid mode falls back to default.

S3: Pure function of quantized phase: same step = same pixels for every phase inside the step (tested: two phases in one step byte-identical points, adjacent step different); frame 0 composed (marks visible); chunk-invariance tested.

S4: Cost bound declared and tested: total marks per frame capped by density bound; halftone worst case columns x rows within watchdog order of magnitude; max-params golden inside budget via CI acceptance. If max params exceed budget, lower caps in this PR.

S5: Goldens: new card at 3 phases (covering all three modes via the previewParams examples is impossible in one golden per phase — default mode moire gets the 3 phase goldens; grid/halftone covered by model tests); all 88 existing goldens byte-identical. Registry 88 -> 89; metadata/ParamSpec complete; docs + PLAN row updated (bg row only).

S6: NaN/seed hygiene (do not repeat #180/#182 minors): legacy float params that parse to NaN/Infinity fall back to default (tested); legacy seed clamped/normalized identically in every route (tested: negative/huge legacy seed resolves like the typed clamp).

S7: PR B `bg/metaballs`: seeded blobs on closed-form paths, fused by scalar field threshold (marching squares over bounded grid, Canvas Path per contour); merge/split as they pass; no physics state.

S8: Typed params: `seed`, `balls` (<=8), `radius`, `speed`, `threshold`; schema ranges; legacy clamped identically, edge tests; NaN/seed hygiene per S6.

S9: Pure function of phase; blob paths closed-form (periodic oscillation), no popping at 0/1 seam (declared + tested); frame 0 composed (blobs fused somewhere); chunk-invariance tested. Cost bound declared: grid cells x balls field evaluations capped (exact product at max stated); contour segments bounded; max-params golden in budget, or coarser grid shipped with honest doc limit in this PR. Registry 89 -> 90; existing goldens intact.

S10: No deferrals, no new `@Ignore`, no deleting/renaming/replacing named tests. No file-wide `@file:Suppress` for new code. Baselines must not grow. No new dependencies. `skills/card-3d-motion/` stays deleted; rootLibs untouched.

S11: Delivery: subject-only conventional commits, empty PR bodies, branches never deleted; final report audits main line by line per item (file:line + test name + CI result).

## Tasks

- A1 | S2,S3,S6 | GenerativePattern model + RED tests | inline | done
- A2 | S1,S2 | card + dispatch + resolver | inline | done
- A3 | S2,S5 | engine spec append + counts + PLAN row + docs | inline | done
- A4 | S4,S5 | goldens via CI generation + cost evidence | inline | in progress
- A5 | S4,S8,S10 | commit A + PR A, CI green on exact head | inline | pending
- B1 | S8,S9 | metaballs model + marching squares + RED tests | inline | done
- B2 | S8,S9 | card + dispatch + resolver + spec/docs | inline | done
- B3 | S9,S10 | goldens via CI + PR B, CI green, merge sequence | inline | pending

## Log

L1: 2026-12-26 Owner batch-10 prompt: ideas 8 then 9 as two sequential PRs from main, B rebases on A; verified base main @05d4de4 (idea 38 merged #183). Same lane-vs-parity conflict as batch 9 verified again (PresetContractTest 88-count + registryIdsMatchEngineSpecs); owner re-approved the bounded CardSpecs exception.

L2: 2026-12-26 PR A code complete: GenerativePattern model (quantizedPhase/stepIndex discrete grid, moire line families, rotated grid, halftone dots; markCount capped at 400 with halftone worst case 20x20), card + inline dispatch + resolver (finite-only floats with NaN/Inf -> default, seed normalized 0..1000000 in every route, invalid mode -> default), engine spec append with mode allowedValues, counts 88->89, PLAN bg row, motion-core section + preset-contract row. RED tests written first (intra-step byte-identity per mode, adjacent-step change, frame-0 composed, mark cap, both-edge clamps typed+legacy, NaN/Inf legacy, seed hygiene). Goldens pending CI generation (temporary workflow); existing 264 must stay byte-identical.

L3: 2026-12-27 Detekt/ktlint layer on new code fixed in code before first push: named constants for strides/offsets/halves, writeRotated via segment array (LongParameterList), gridMarks seed param dropped (UnusedParameter), alphaFor inlined into card+test and columns/rows merged into gridAxes (TooManyFunctions 12->10), long test line wrapped. Local detekt+ktlint CLIs clean on the new files.

L4: 2026-12-27 First CI generation run failed at compileKotlinJvm: in `gridAxes` the infix `to` bound tighter than the parenthesized second operand, reading `(columns to rowsExpr) * ...` shapes as Pair.times errors (GenerativePattern.kt:293/297). Rewritten with explicit locals + return; semantics identical.

L5: 2026-12-28 Second generation run failed at the same lines: real cause was type inference in halftoneMarks — `if (columns <= 1) HALF(Double) else Float` infers Number, breaking `u * DOT_FREQ` and FloatArray stores (293/297/298). The earlier infix diagnosis was wrong. u/v now explicitly typed Float via HALF.toFloat().

L6: 2026-12-28 Third generation failed at :293 again: with u/v Float, `u * DOT_FREQ` (Double) no longer matches `Noise.noise2(Long, Float, Float)` (and overload resolution picked the table variant). Coordinates now convert with explicit `toFloat()` at the noise2 boundary. The Number-inference fix from L5 stands for the FloatArray stores.

L8: 2026-12-27 Fourth generation finally compiled and ran the golden gate: moire preview threw IndexOutOfBounds (index 72, length 72) at writeLineFamily — the moire buffer was sized density*4 but each pair writes two line families (density*8). Buffer size fixed; moire markCount already declared density*2 marks, unchanged.

L9: 2026-12-26 Visual check of the CI moiré golden showed a radial fan (both line families through the canvas center with per-pair angles), not moiré interference. Redesigned: two families of parallel lines at slightly different angles/spacings with per-line perpendicular offsets (true interference beat), still density*2 marks and the same buffer size. Goldens regenerated in CI again; the 264 existing must stay byte-identical.

L10: 2026-12-26 First true-moire golden read too subtle at default density 18 (angle offset 0.22, spacing ratio 1.15). Default density raised to 28, spacing ratio 1.35, angle offset 0.38 for a readable beat within the same caps (max density 40, 400-mark bound unchanged); spec previewParams updated to match. Regenerated in CI again (264 existing verified byte-identical in that artifact too).

L11: 2026-12-26 Visual check of the strengthened moiré still read as near-uniform crosshatch at default density (beat wavelength too long). Angle offset raised to 0.65 rad and spacing ratio to 1.6; one more CI regeneration, then the look ships as-is (declared subtle in docs if still quiet).

L13: 2026-12-28 Build failed only on my own JVM tests (acceptance green): (1) intra-step phases 0.30/0.34 straddle a 12-step boundary (fix: 0.26/0.33, same step); (2) halftone mark components are 3 floats/mark, test expected ×4 (fix: ×3); (3) grid buffer short by one segment per axis because columns/rows loops are inclusive (columns+1 lines) while sized columns+rows (fix: +(columns+rows+2) buffer; markCount already declared the inclusive count).

L14: 2026-12-28 Next CI layer: detekt on the card block (MaxLineLength on the alpha line, MagicNumber strides) plus my markCount(GRID,0) assert (grid at density 0 still draws its border lines — count is 5, not 0; moiré is the mode that empties). Card strides now use the public LINE/DOT_COMPONENTS constants, alpha line wrapped, HASH_STRIDE removed, assert retargeted to MOIRE.

L15: 2026-12-28 Next CI layer: ktlint `Missing newline after "("` / `before ")"` on the wrapped seed expression in dispatch (CardRegistry.kt:1050-1051). Reformatted to opening/closing-paren-on-own-line with `.coerceIn` attached; semantics unchanged.

L16: 2026-12-28 Next ktlint layer in GenerativePattern.kt constants tail: needless blank lines (320) and declaration spacing (326) left by the gridAxes splice. Constants block normalized; semantics unchanged.

L13: 2026-12-27 PR B code complete on feat/metaballs (rebased on merged A): Metaballs model (periodic integer-cycle orbits = seam-closed by construction, squared-inverse field, 16-case marching squares with quantized-endpoint stitching, 41x41 grid, MAX_FIELD_EVALUATIONS=13448, contours capped 4000 points), card with gradient fills, resolver+dispatch clamped identically with NaN/seed hygiene, engine spec appended, counts 89->90, PLAN bg row (5) + docs. RED tests first (purity, seam continuity incl. contour equality 0 vs 1, frame-0 fusion, centers in margin, cost bound product, both-edge clamps typed+legacy, NaN/Inf). Goldens pending CI generation; existing 267 must stay byte-identical.

L14: 2026-12-27 Detekt layer on Metaballs.kt fixed pre-push via local CLI: radius share constants, single-jump stitch loop (while + matched flag instead of two breaks), CASE_SEGMENTS literals suppressed at the declaration (marching-squares topology table, not tuning values). Local detekt+ktlint clean on the new files.

L15: 2026-12-29 First B generation failed at compile: interp() `(from + to) / TWO` mixes Float with the Double constant (same class of bug as generative halftone). Divisor converted via TWO.toFloat().

L16: 2026-12-29 Generation then hit interpreter stand-ins inside stitch (`'get' on Float has no binding` :326, `Float.get.lastIndex` :358, then lastIndex again after the index-loop rewrite): List.size/lastIndex over freshly built chains degrade in cold interpreted paths. stitch rewritten over explicit FloatArray chains with parallel IntArray counts — no size/lastIndex/addAll on hot collections, same contour semantics.

L17: 2026-12-29 Flattened-stitch generation failed at compile: `FOUR_INT` unresolved (appendChain used it; the constant was never declared in this file). Declared; no other change.

L19: 2026-12-29 Regeneration succeeded but produced blank metaball frames (identical 1549-byte PNGs, no interpreter findings) — the cold interpreted path destructures `ballCenter`'s Pair per blob (`val (cx, cy) = ...`) inside ballCenters, which degrades silently. ballCenters now reads center.first/second directly (no destructuring in the hot path); math unchanged. Regenerating again before accepting any golden.

L20: 2026-12-29 That regeneration still produced blank frames with zero interpreter findings (successful render, empty contours). Probable cause: the hot path still crosses several interpreter-fragile idioms (List<FloatArray> segment collections built and consumed in the same chunk, Pair returns from ballCenter). contours/stitch rewritten over a flat FloatArray segment buffer with explicit counts and no Pair/List-of-arrays crossing function boundaries in the hot path. Regenerating again; blank PNGs are not accepted as goldens.

L27: 2026-12-31 Flat-buffer generation failed at compileKotlinJvm: MetaballsCard referenced Metaballs.LINE_COMPONENTS, but that public constant lives on GenerativePattern (the contour point count threshold is four floats). Reference corrected to GenerativePattern.LINE_COMPONENTS; no semantics changed.

L28: 2026-12-31 Flat-buffer generation then reached the interpreter and crashed for real: IndexOutOfBounds at writeEdge (index 4, length 4). Root cause in appendCellSegments: it always wrote four endpoints (two segments) but allocated only `added` segments, so single-segment cells overran the grown buffer. Writes now emit exactly the case's segment count (first pair always, second pair only for saddles).

L26: 2026-12-30 Diagnostic preview isolated the remaining silent degradations: `'get' on Float has no binding` and `'Array' is not available in previews` in Metaballs.kt cold paths. Root-causes removed structurally: ballCenter Pair no longer destructured in hot paths (writeBallCenter into flat triples), contours() List<FloatArray> replaced by flat ContourData(points, offsets, counts) with explicit counts, CASE_SEGMENTS Array<IntArray> global replaced by scalar when(mask) edge selection, card consumes flat buffer by index. Diagnostic preview and workflow step removed. Regenerating again; blank PNGs still not accepted.

L25: 2026-12-29 Flat-buffer regeneration still produced the identical blank md5 with zero interpreter findings. Remaining structural suspect: per-contour Path allocation in the card loop. Card drawing rewritten to one Path with moveTo subpaths (the liquid-waves pattern), one drawPath. Regenerating; blank PNGs still not accepted.

L24: 2026-12-29 Diagnostic preview isolated the root cause: interpreter warnings `'get' on Float has no binding` (Metaballs.kt:275 region) and `'Array' is not available in previews` (:347) — Array<FloatArray> chains and Pair returns degrade silently in cold interpreted paths, emptying contours with zero errors. stitch/tryAttach rewritten over a single flat FloatArray buffer with offset/count arrays (no Array-of-arrays, no Pair, no destructuring in the hot path); diagnostics file removed. Regenerating; blank PNGs still not accepted.

L21: 2026-12-29 Regeneration with center.first/second still produced blank frames (identical md5). Next suspect in the cold interpreted path: `CASE_SEGMENTS[mask] ?: return` over a Map — map get/elvis degrades silently to empty segments everywhere, matching the symptom (valid render, zero contours, zero findings). Table is now a plain Array<IntArray> indexed directly; no map, no elvis in the hot path.

L22: 2026-12-29 That regeneration still produced identical blank frames. Next suspect: the card itself — `for (contour in contours)` iterates a List returned from a hot function; in the pinned interpreter that iteration can degrade to empty silently (flow-field's card uses index-while over its own arrays for this reason). Card loop converted to explicit index/count iteration; contours() return type unchanged. Regenerating again.

L23: 2026-12-29 That regeneration (42c09af) still produced the identical blank md5 while the 267 existing stayed byte-identical: the for-loop was not the cause either. Adding a temporary in-tree diagnostic preview (centers as red discs, field value as green disc radius, first contour points as cyan dots) rendered standalone by the CI generation workflow to isolate which layer (centers/field/contours/draw) collapses in the interpreter. Diagnostic file deleted before merge.

L18: 2026-12-29 Next generation compiled and ran the gate, failing inside stitch: `Expected a number, found Array.to.second.size` at appendChain destructuring — Pair.second.size degrades when the pair is built and consumed in the same hot interpreted chunk. appendChain/Pair removed from the hot path: growth inlined in stitch with explicit copy helpers and parallel count array (no Pair, no .size on function-returned arrays).

L16: 2026-12-29 Second B generation failed at compileTestKotlinJvm: seam assert compared Float values with a Double tolerance overload. Test now compares via toDouble(); production code untouched.

L17: 2026-12-29 Generation reached the golden gate and tripped the stock 2s watchdog on Golden_bg_metaballs_p25: the field sampler recomputed ballCenter (9 hash01 + trig) per ball per node, ~15x the declared product. Restructured: centers+radii computed once per frame (ballCenters/fieldAt), grid 41->33 (MAX_FIELD_EVALUATIONS 8712), docs limit updated. Same field values, roughly 1/15 the interpreted work per frame.

L18: 2026-12-29 Generation then reached the gate but the interpreter degraded `stitch` internals (`'get' on Float has no binding` at :326, `Expected a number, found Float.get.size` at :351): List.size/lastIndex over freshly built chains resolve to stand-ins in cold paths. stitch rewritten with explicit index counters and lastIndex-derived sizes only; contours/cartesian semantics unchanged.

L12: 2026-12-26 Final moiré regeneration (run 52281176909) succeeded; artifact re-verified (264 existing byte-identical) and the golden now shows a readable interference beat. PNGs taken from the artifact, temporary workflow deleted in the same commit. PR A opened on this head.
