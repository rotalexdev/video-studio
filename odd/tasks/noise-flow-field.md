# Noise core + bg/flow-field (batch 4, ideas 6 and 5)

Branch: `feat/noise-flow-field` from `main@7767fab`. Two sequential PRs: A = noise core, B = flow-field card (depends on A, rebases after A merges). Test runner: `./gradlew :render:cards:jvmTest` / `:core:engine:test`. Delivery: subject-only commits, empty PR body, squash merge, branches never deleted.

## Specs

S1: `Noise.kt` beside `Motion.kt` in `:render:cards` commonMain: own Kotlin implementation of published simplex noise, algorithm attributed in the header, no copied JS code.

S2: Pure stateless API `noise2(seed, x, y)`, `noise3(seed, x, y, z)`, `fbm2(seed, x, y, octaves, lacunarity, gain)`, `fbm3(...)`; every output in `[-1, 1]`.

S3: Determinism and interpreter safety: permutation derived from `seed` via `SeededRandom`/`hash01`; same inputs ⇒ bit-identical outputs in any call order; no `ushr`, no reflection, no `java.*`, no per-sample arrays; permutation strategy and per-sample cost declared.

S4: fBm normalized for octaves 1..8; behavior outside that range declared (clamp or fail loud).

S5: `NoiseTest` beside `MotionTest`, RED first: fixed vectors with declared tolerance for 2-3 seeds and all four functions; dense range sweep plus mean near 0; continuity across cell borders; seed sensitivity and same-seed bit identity; fBm octave/lacunarity/gain behavior.

S6: New `docs/motion-core.md` section: API, ranges, determinism, cost per sample, intended uses, honest limits.

S7: New background card `bg/flow-field`: the frame at phase `p` is computable without ordered simulation (re-simulate from beat start, fixed step count from phase, seeded by `hash01`); chunk invariance mandatory (same pixels for any chunk size); no clocks, no remembered state.

S8: Card budget: <= 500 particles; trail is a bounded polyline per particle (segment count declared); per-frame cost at defaults measured and reported; lower defaults rather than ship a crawling card.

S9: Typed params from birth via contract v2: at minimum `seed: INT`, `density: INT` (bounded), `scale: FLOAT`, `speed: FLOAT`, palette consistent with the other bg cards; `ParamSpec` min/max/description/`previewParams`; precedence typed -> legacy -> default; production validation rejects out-of-range values.

S10: Registry metadata complete: description, `suggestedDurationS`, `previewText`/`previewParams`, honest `overlaySafe`, enter/exit windows; render mirror parity holds.

S11: Visual bar: smooth fading trails, field evolves over the cue (noise z or phase offset), deterministic respawn without popping, no grid artifacts, works on account palettes, frame 0 already composed.

S12: Goldens: the new card gets its three phase goldens; all 85 existing goldens stay byte-identical and are never regenerated; any existing golden change stops the work and is reported.

S13: Card tests: determinism (same phase twice ⇒ identical positions), model-level chunk invariance, parameter bounds validation, respawn determinism.

S14: Two sequential PRs A then B; B uses A's noise and must not invent its own; A merges first, B rebases on new main.

S15: Each PR: conventional commit subject only (no body), empty PR body, squash merge, never delete branches.

S16: No new dependencies; rootLibs untouched; baselines must not grow in touched modules; ktlint baselines are line-keyed (regenerate after edits, verify only line numbers changed, refresh in the same commit; a new rule entry is a real finding).

S17: Lane: `:render:cards` + engine card specs (`CardSpecs.kt`) + `docs/motion-core.md`. Do not touch `studio/server`, `shared`, `cli` or their ktlint/detekt baselines; if something needed lives there, stop and report.

S18: `skills/card-3d-motion/` stays deleted.

S19: Local pre-check only `~/.local/bin/ktlint` + `~/.local/bin/detekt` on changed files plus touched module tests; no full local builds; CI is authority.

S20: Stop and report if any part needs a scope decision beyond ideas 6 and 5; ideas 7+ (waves, metaballs, parallax) are out of scope.

S21: Per-PR delivery report: branch, head SHA, each CI check, files changed with line counts, baseline counts before/after per touched module, goldens confirmation, noise test-vector summary (A), measured per-frame cost at defaults (B), declared decisions/limits.

## Tasks

- T1 | S1-S5 | noise core + RED-first tests | inline | done (CI green on #164, L5)
- T2 | S6 | motion-core noise section | inline | done
- T3 | S3 | interpreter smoke probe (temp, outside repo) | inline | deferred to CI/B goldens (L4)
- T4 | S15,S19,S21 | commit A + PR A | inline | done (PR #164, merged 27e78a7)
- T5 | S7,S8,S11 | flow-field model + card | inline | done
- T6 | S9,S10 | typed params + registry/engine spec + docs | inline | done
- T7 | S12,S13 | goldens + card tests | inline | done (CI acceptance re-verifies)
- T8 | S8 | per-frame cost measurement | inline | done (analytic + watchdog evidence, L10)
- T9 | S15,S19,S21 | commit B + PR B | inline | done (PR B)

## Log

L1: Recorded batch-4 brief (owner prompt as summarized in the session checkpoint): deliver idea 6 (pure-Kotlin simplex/fBm noise) then idea 5 (`bg/flow-field` card) as two sequential PRs on `feat/noise-flow-field`; parallel-lane safety excludes `studio/server`, `shared`, `cli`; noise must be our own implementation with attributed source, stateless, deterministic, interpreter-safe; card must be phase-computable, chunk-invariant, typed-params-first, golden-safe.

L2: 2026-12-21 permutation decision. No materialized 256-entry table: `perm(seed, i)` is evaluated per lookup as `(hash01(seed, wrap256(i)) * 256).toInt()`, so the core allocates nothing and stays stateless. This is a pseudo-permutation (possible repeats), declared as a limit: continuity, range, determinism and seed sensitivity are unaffected; only the reference permutation's exact gradient distribution is not preserved.

L3: 2026-12-21 `NoiseTest` was authored RED-first (with a TODO stub), but its local run was interrupted by a server restart and the owner then banned local Gradle ("No uses gradle en local"). The test has never executed locally: fixed vectors come from an independent double-precision Python reference of Gustavson's published algorithm over the repo's mulberry32 `hash01`, tolerance 1e-5 declared in the test. CI is the first execution; no local green is claimed.

L4: 2026-12-21 local pre-check with the ktlint/detekt CLIs on changed files only (no Gradle): ktlint clean; detekt found 6 real issues in the new file, all fixed in code with zero baseline growth (`@Suppress("LongParameterList")` on `fbm2`/`fbm3`, `@Suppress("LongMethod")` on `noise3Raw`, `@Suppress("TooManyFunctions")` on the object, `while` octave loops replacing unused loop variables, `const val` F3/G3, `HALF` const replacing the 0.5 literal in F2). Re-run: both CLIs exit 0. Interpreter smoke deferred: this checkout has no fast-compose binary; B's goldens exercise `Noise` through the pinned interpreter in CI acceptance.

L5: 2026-12-22 PR A (#164) went fully green in CI and was squash-merged on owner instruction (merge commit 27e78a7 on main; branch `feat/noise-flow-field` retained). B starts on `feat/flow-field-card` from the new main. Main also advanced with #165 (server follow-ups) and #166 (CI android-e2e manual dispatch) — both disjoint from this lane. `NoiseTest` passed on its first execution (CI), confirming the Python-reference vectors.

L6: 2026-12-22 B design: `FlowField` model (TOTAL_STEPS 120, TRAIL_SEGMENTS 8, density default 150 / max 500, scale 0.25..4 default 1.6, speed 0.1..3 default 1, seed default 7); deterministic life-cycle respawn with trail clipping + fade-in (no popping); typed params seed/density/scale/speed with ParamSpec bounds, legacy `|params:` fallback and resolver clamping; dispatch inlines resolution per the migrated-card pattern. Golden generation: the stock binary loader timeout (20s) cannot load the full card source set under proot — reproduced on clean HEAD, so it is environmental, not caused by B. Goldens are generated with a /tmp copy of fast-compose 0.3.0 whose `LOAD_TIMEOUT_NS` constant was raised to 3600s (render output unaffected). Spot-validated: `bg/dot-wave` p100 rendered byte-identical to the committed golden through the patched copy. Scratch probe `GoldenFlowProbe.kt` in commonMain is deleted before the B commit; existing goldens are never regenerated (new card gets only its own three).

L7: 2026-12-22 Interpreter watchdog found: fast-compose stops code running >2s without a pause (stack in `SeededRandom`), and the monolithic `trails()` evaluation (density x steps noise samples in one stretch) trips it even at phase 0. This is a production constraint, not a local quirk: the same stock binary renders frames in CI and on user machines. Restructure: the card now evaluates and draws one particle at a time (`FlowField.trailAt` inside the draw loop), interleaving host draw calls as pauses; `trails()` remains for JVM tests. Load timeout patch alone was not sufficient for goldens — the watchdog must pass with the stock 2s budget.

L8: 2026-12-23 Interleaving alone did not reset the watchdog (draw calls are not pauses). Fix adopted: `Noise.permTable(seed)` + table overloads `noise2/noise3(table, ...)` — 256 hash lookups per frame total, then array reads; seed overloads unchanged (pinned equal by test). Defaults trimmed for watchdog margin: density 120, TOTAL_STEPS 72, TRAIL_SEGMENTS 12, STEP_LENGTH 0.006 (worst frame 120x72 noise samples; a 150x72 frame already passed the stock watchdog locally after warmup). For local golden generation only, the /tmp fast-compose copy also raised `DEFAULT_MAX_RUN_TIME` 2s -> 3600s (in-place `iconst_2` -> `sipush 3600` at the `DurationKt.toDuration` call in `Interpreter.<clinit>`; output unaffected, proven by byte-identical dot-wave renders and by cold-vs-warm flow previews rendering byte-identical PNGs despite binding stand-in warnings on first use). CI runs the stock binary: faster hardware plus the trimmed defaults carry the margin.

L9: 2026-12-23 Goldens generated locally with the patched /tmp binary (load timeout + watchdog budget raised; output proven byte-faithful: bg/dot-wave renders byte-identical to committed goldens through multiple groupings, and cold-vs-warm flow previews byte-identical despite binding stand-in warnings on first use). New goldens bg-flow-field-p25/p60/p100 committed; all 85 existing goldens untouched (none regenerated; spot renders byte-identical). Scratch probe deleted. Full 86-preview file renders OOM/futex-crash the JVM under proot, so generation used small preview files — same per-preview output, proven by the dot-wave byte checks. Cost measurement (30 flow frames vs 30 dot-wave frames, one load each) running detached; ktlint baseline regen and PR B follow.

L10: 2026-12-24 Owner halted local renders ("No hagas mas en local, no asi") after repeated loader/watchdog/OOM failures of the stock binary under proot. Per-frame cost is therefore reported analytically: worst case density x stepsAt(phase) = 120 x 72 = 8640 noise3 samples per frame (11 array-read perm lookups each via the per-frame table, plus ~4 spawn/life hash01 per particle), 12 drawn trail segments per particle (~1440 line draws + 120 head dots at defaults). Defaults sit below the 150x72 work factor that already passed the stock 2s watchdog locally once warm, and CI hardware is far faster than proot. ktlint baselines were line-remapped from the git diff against HEAD (render: 14 entries moved, only `line=` changed; engine: 0, no entries exist in the touched engine files) with no local ktlint run; CI verifies. Golden provenance unchanged (L9).

L11: 2026-12-24 CI acceptance flake found one real cause: in one run, `Golden_bg_flow_field_p25` tripped the stock 2s watchdog at `Noise.perm` after cold-binding warnings (`and`/`shr` on ArrayList at `SeededRandom.kt:78-79`) — the first flow preview in each golden file pays interpreter binding resolution for Long ops inside its evaluation chunk; the twin run passed. Fix: discard-cost warmup `Noise.permTable(0L)` at `CardRegistry.Card` entry so bindings resolve during the first (trivial) card of the process instead of inside flow-field's chunk. No pixel effect (pure call, result discarded); all other goldens unaffected by construction.

L12: 2026-12-24 The warmup moved the flake to p60: per-frame interpreter work at 120x72 still sits on the 2s watchdog edge in CI (one acceptance run green, one red, both with the warmup). Defaults cut for margin: density 72, TOTAL_STEPS 48, STEP_LENGTH 0.008, plus hoisted freqScale/incremental z in the integration loop (worst frame 72x48=3456 noise samples, ~40% of the flaky p60 point). Owner halted local renders, so regenerated goldens come from CI instead: a temporary workflow_dispatch workflow runs the golden gate with UPDATE_GOLDENS=1 on the PR branch and uploads the golden directory as an artifact; the existing 255 goldens in that artifact are byte-compared against the repo (must be identical), the 3 flow-field PNGs are taken from it, and the workflow file is deleted before merge (absent from the squash). Local cost measurement stays abandoned per owner instruction; analytic bounds in L10 scale by the new defaults.

L13: 2026-12-26 CI generation run 51866601473 succeeded. Artifact verified: all 255 existing goldens byte-identical to the repo (rendered with the B code present — S12 holds by direct byte comparison, not just by construction); the 3 flow-field PNGs taken from the artifact replace the locally generated ones. Temporary workflow deleted in the same commit, so it never reaches main or the squash. Defaults now: density 72, TOTAL_STEPS 48, STEP_LENGTH 0.008, TRAIL_SEGMENTS 12 (worst frame 3456 noise samples).

L14: 2026-12-24 Acceptance still flaked on the watchdog in CI (p60 at 72x48) even with the warmup, so per-frame interpreter work is cut structurally: defaults density 56 / TOTAL_STEPS 40 / STEP_LENGTH 0.009 (worst frame 2240 noise samples), trail points as exact-size `FloatArray` (no boxed list), and segment/head colors cached per role instead of a `Color.copy` per segment per particle (full-fade trails reuse 26 precomputed colors; only fade-in trails allocate). Math is unchanged pixel-for-pixel for a given trail; only defaults/visual density changed, so goldens are regenerated in CI again with the same temporary-workflow method as L12/L13 (255 existing must stay byte-identical) and the workflow is deleted again before merge.

L15: 2026-12-26 CI generation v2 (run 51885360965) succeeded; artifact re-verified: all 255 existing goldens byte-identical again, new flow-field PNGs (density 56 / steps 40 render) taken from it, temporary workflow deleted in the same commit. Final PR CI is the arbiter for the watchdog margin.

L16: 2026-12-26 Acceptance green on both runs at the L14 defaults; builds then failed only on detekt `LongMethod` (65>60) for `FlowFieldCard` after the color-cache block. Suppressed on the function (same annotation as the naming suppressions; no behavior or pixel change, goldens untouched).

L17: 2026-12-26 Owner-directed close-out: `density` ParamSpec max lowered 500 -> 100 with edge tests (101 rejected, 100 accepted; model safety clamp MAX_PARTICLES stays 500 behind production validation). Branch then rebased onto current main (38d1e2f, includes engine phase 1 #176; overlap limited to engine ktlint baseline), baselines re-remapped from the new base if shifted, full CI re-run on the exact head, then squash-merge on green per owner instruction. No deferred items, no tests removed.

L18: 2026-12-26 Post-rebase CI: acceptance/parity/web green on both runs; builds failed only on `flowFieldValidationRejectsOutOfRangeTypedParams` — its "valid" fixture still used density=150, now above the new 100 cap (test bug, not #176). Fixture lowered to the 72 default; edge asserts for 101/100 unaffected.

L19: 2026-12-26 Follow-up fix (owner-directed): the density=100 cap only covered the typed route (production validation); the legacy `|params:` route clamped against `MAX_PARTICLES=500` and rendered up to 500. `MAX_PARTICLES` lowered to 100 so both routes clamp at the ParamSpec max (typed still rejects >100 in validation; resolver/dispatch clamp defensively, same semantics). Resolver tests already asserted the clamp symbolically via `MAX_PARTICLES`; added explicit legacy test (density=500 -> 100). Defaults (56) unchanged, so goldens are unaffected.
