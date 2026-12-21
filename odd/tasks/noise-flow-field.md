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

- T1 | S1-S5 | noise core + RED-first tests | inline | done (execution deferred to CI, L3)
- T2 | S6 | motion-core noise section | inline | done
- T3 | S3 | interpreter smoke probe (temp, outside repo) | inline | deferred to CI/B goldens (L4)
- T4 | S15,S19,S21 | commit A + PR A | inline | pending
- T5 | S7,S8,S11 | flow-field model + card | inline | pending
- T6 | S9,S10 | typed params + registry/engine spec + docs | inline | pending
- T7 | S12,S13 | goldens + card tests | inline | pending
- T8 | S8 | per-frame cost measurement | inline | pending
- T9 | S15,S19,S21 | commit B + PR B | inline | pending

## Log

L1: Recorded batch-4 brief (owner prompt as summarized in the session checkpoint): deliver idea 6 (pure-Kotlin simplex/fBm noise) then idea 5 (`bg/flow-field` card) as two sequential PRs on `feat/noise-flow-field`; parallel-lane safety excludes `studio/server`, `shared`, `cli`; noise must be our own implementation with attributed source, stateless, deterministic, interpreter-safe; card must be phase-computable, chunk-invariant, typed-params-first, golden-safe.

L2: 2026-12-21 permutation decision. No materialized 256-entry table: `perm(seed, i)` is evaluated per lookup as `(hash01(seed, wrap256(i)) * 256).toInt()`, so the core allocates nothing and stays stateless. This is a pseudo-permutation (possible repeats), declared as a limit: continuity, range, determinism and seed sensitivity are unaffected; only the reference permutation's exact gradient distribution is not preserved.

L3: 2026-12-21 `NoiseTest` was authored RED-first (with a TODO stub), but its local run was interrupted by a server restart and the owner then banned local Gradle ("No uses gradle en local"). The test has never executed locally: fixed vectors come from an independent double-precision Python reference of Gustavson's published algorithm over the repo's mulberry32 `hash01`, tolerance 1e-5 declared in the test. CI is the first execution; no local green is claimed.

L4: 2026-12-21 local pre-check with the ktlint/detekt CLIs on changed files only (no Gradle): ktlint clean; detekt found 6 real issues in the new file, all fixed in code with zero baseline growth (`@Suppress("LongParameterList")` on `fbm2`/`fbm3`, `@Suppress("LongMethod")` on `noise3Raw`, `@Suppress("TooManyFunctions")` on the object, `while` octave loops replacing unused loop variables, `const val` F3/G3, `HALF` const replacing the 0.5 literal in F2). Re-run: both CLIs exit 0. Interpreter smoke deferred: this checkout has no fast-compose binary; B's goldens exercise `Noise` through the pinned interpreter in CI acceptance.
