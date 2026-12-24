# Strict render engine — Phase 1: correctness + instrumentation

Branch: `feat/strict-engine-phase1` from `main` @ `f2a641d`. Delivery: one PR, squash, empty body. Test runner: `./gradlew build` in CI only (no local Gradle per owner rule); local checks are ktlint/detekt CLIs. Design source: `motor-estricto.md` (attached registry doc, approved by Jessica 2026-12-23).

## Specs

- S1 Resume key complete: hash of `Frames.kt` + density/size + hash of card sources + fast-compose version/binary hash + font identity. Draft-then-resume-final must not reuse draft PNGs; a card change with identical dimensions must not pass silently. Test both.
- S2 Validate reused PNGs by hash and dimensions; truncated PNG with correct count is re-rendered, not reused.
- S3 Clean the chunk directory before re-rendering; stale PNGs from a larger previous chunk cannot break the expected count.
- S4 Pre-render audio validation: script duration vs WAV compared before rendering, coverage validation runs in the render path, `-shortest` silent truncation becomes an explicit error or a declared, reported decision. No silent pair.
- S5 Instrumentation in `render_report.json`: wall time per stage (plan, generate, fast-compose per chunk with attempts, assemble, ffmpeg, QA split) and per chunk, binary versions/hashes, PNG bytes, cache hits/misses. Structured, versioned schema.
- S6 Atomic lock with pid/age or equivalent; crashed lock recovers.
- S7 Hard rules: no deferrals, no new `@Ignore`, no deleting/renaming/replacing named tests, baselines never grow, `rootLibs` untouchable, no new dependency, render/cards/goldens untouched (new conformance goldens only where a phase declares them — Phase 1 declares none).

## Tasks

- T1 (S1,S2,S3) Chunk resume metadata + complete key, PNG hash/dimension validation, chunk cleaning before render. Route: inline. Risk: none (additive metadata; legacy dirs fall back to Frames.kt+dims+count).
- T2 (S4) Pre-render coverage + narration-vs-plan duration validation (tolerance 0.2 s = existing QA audio-duration threshold); remove `-shortest` so truncation surfaces as QA/pre-render errors, never silent. Fixture coherence: `RenderVideoServiceTest.narration()` becomes exact-duration; `FfmpegQaTest` argv expectation drops `-shortest` (names/intent preserved). Route: inline.
- T3 (S5) Versioned instrumentation DTOs in `render_report.json` (additive `instrumentation` field on the QA report), stage/chunk timings, attempts, PNG bytes, cache hits/misses, binary identities. Route: inline.
- T4 (S6) Atomic lock (`createFile`) with pid + start epoch; dead-pid or over-age lock recovers with a reported warning; live/legacy lock aborts untouched. Route: inline.
- T5 (S1-S6) Tests: new `StrictRenderPhase1Test` (draft-resume, card-change, font-change, truncated/corrupt PNG, stale cleaning, audio mismatch, coverage gap, no-`-shortest`, lock recovery/blocking, instrumentation shape + resume hit). Docs: PLAN render notes. Baselines regenerated line-only. Route: inline.

## Log

- L1 (2026-12-23, user verbatim, Phase 1 excerpt): "Phase 1 — correctness + instrumentation (one PR). Verified defects to close, RED first: Resume key complete: hash of `Frames.kt` + density/size + hash of card sources + fast-compose version/binary hash + font identity. Draft-then-resume-final must not reuse draft PNGs; a card change with identical dimensions must not pass silently. Test both. Validate reused PNGs by hash and dimensions; truncated PNG with correct count is re-rendered, not reused. Clean the chunk directory before re-rendering; stale PNGs from a larger previous chunk cannot break the expected count. Pre-render audio validation: script duration vs WAV compared before rendering, coverage validation runs in the render path, `-shortest` silent truncation becomes an explicit error or a declared, reported decision. No silent pair. Instrumentation in `render_report.json`: wall time per stage (plan, generate, fast-compose per chunk with attempts, assemble, ffmpeg, QA split) and per chunk, binary versions/hashes, PNG bytes, cache hits/misses. Structured, versioned schema. Atomic lock with pid/age or equivalent; crashed lock recovers."
- L2 (2026-12-24): `motor-estricto.md` was not present on this machine (bounded searches + Engram); stopped and reported instead of guessing. Owner attached the file; verified its base `f2a641d` matches current `main` and its file:line evidence against the code (resume key at `RenderVideoService.kt:164-187`, lock at `:70-74`, `-shortest` at `FfmpegEncoder.kt:47`).
- L3 (2026-12-24): Design decisions recorded: audio tolerance reuses the existing QA audio-duration threshold (0.2 s) against planned duration; `-shortest` removed (mismatch then fails pre-render or QA gate, never silently); fonts are runtime/system resolved (no repo mechanism), so font identity = hash of declared font dirs (env `FAST_COMPOSE_FONTS` + user font dirs) behind an injectable seam, empty set hashes as `none`; binary identity = path + sha256 (version identity). RED is not locally executed (owner no-local-Gradle rule); CI on the exact head SHA is the authority.
- Next: implement T1-T5, local ktlint/detekt, push, PR, iterate CI, squash merge.
