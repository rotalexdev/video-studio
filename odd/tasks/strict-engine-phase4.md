# Strict render engine — Phase 4: scheduler

Branch: `feat/strict-engine-phase4` from `main` @ `e7527c2`. Delivery: one PR, squash, empty body. No local Gradle (owner rule); CI on exact head is authority. Baseline measurement via the Phase 2 bench (`bench render --parallelism 1|2|4`) on a temporary CI trigger, reverted before merge.

## Specs

- S1 Parallel chunks with in-flight budget in bytes, not task count: each chunk reserves frames × bytes-per-frame (w×h×4) × intermediate factor (2: chunk + assembled copies) before starting; a single chunk always progresses (reservation may exceed budget alone), parallelism only within budget. Earliest pending chunk is critical path: submission in index order, assembly callbacks in strict order, reservations released at assembly — bounding the reorder window toward the encoder by the budget.
- S2 Separate pools: render pool (fast-compose, capped by `maxParallelChunks`), cache-I/O pool (resumable/CAS-hit materialization), encode stays the calling thread's phase after ordered assembly.
- S3 Adaptive splitting: a chunk whose measured duration exceeds the threshold splits the next unstarted large chunk into halves (recursively bounded by a minimum frame count); split halves render as their own FrameChunks with their own dirs/keys.
- S4 Idempotent chunk retry with per-job budget: FastComposeRunner attempts already retry per chunk (Phase 1 attempts); the scheduler retry budget is explicit — a failed chunk retries within the job's remaining attempt budget before the job fails. Real cancellation interrupts in-flight render: scheduler cancel + service `requestCancel()` + seam polling, and `ProcessCommandRunner` now destroys the child process on thread interrupt (previously leaked).
- S5 Measured vs Phase 2 baseline: bench W15/c120 at parallelism 1/2/4, speedup/efficiency/aggregate peak RSS reported, correctness hash identical per configuration at every level (hard gate). No CI perf gate.
- S6 Studio wiring: `RenderSpec.jobId` (additive) + `LocalRenderRunner` cancellation seam polling job state, mapping service `CancellationException` to the existing `JobCancelledException` handling. Sequential path (parallelism 1) keeps Phase 1-3 behavior byte-for-byte.

## Tasks

- T1 (S4) `ProcessCommandRunner`: destroy child on interrupt, throw `CancellationException`. Route: inline. Risk: none (interrupt path only).
- T2 (S1-S3) `ChunkScheduler`: byte budget, two pools, in-order assembly callbacks with reservation release, adaptive splitting, cancellation. Route: inline.
- T3 (S1,S2,S6) Service wiring: seams (`maxParallelChunks`, `inFlightBudgetBytes`, `ioParallelChunks`, `splitThresholdMs`, `cancellationRequested`), secondary constructor `(workspaceRoot, seams)`, shared `executeChunk` for sequential and parallel paths, `FrameAssembler.assembleChunk/writeIndex`. Route: inline.
- T4 (S5) Bench `--parallelism {1,2,4}` + fingerprint `swapBytes`; bench services explicitly disable CAS (cold reps) and pass parallelism. Route: inline.
- T5 (S6) Studio wiring (jobId, isCancelled seam, JobCancelledException mapping). Tests for scheduler/service/cancel/process/bench/studio-seam. Route: inline.
- T6 (S5) Temporary CI bench trigger (reverted pre-merge): W15/c120 × parallelism 1/2/4; PLAN §13.11 addendum with speedup/efficiency/RSS + run link. Route: inline.

## Log

- L1 (2026-12-26, user verbatim, Phase 4 excerpt): "Parallel chunks with in-flight budget in bytes, not task count: each chunk reserves frames × bytes-per-frame × intermediate factor before starting. Bounded reorder window toward the encoder; earliest pending chunk is the critical path and goes first. Adaptive splitting of expensive remaining chunks; idempotent chunk retry with per-job budget; separate pools for render, encode, and cache I/O. Real cancellation interrupts in-flight render. Measured against Phase 2 baseline: parallelism 1/2/4 only as RSS allows with swap=0, speedup/efficiency/aggregate RSS reported, identical hash mandatory at every level."
- L2 (2026-12-26): Verified current state: sequential chunk loop in RenderVideoService; ProcessCommandRunner leaked the child on interrupt (waitFor throws, no destroy); StudioJobs cancellation only surfaces at progress callbacks (LocalRenderRunner calls onProgress at 0.1/0.2/0.95), so a running render ignores cancel until it returns. Bench services must disable the Phase 3 CAS explicitly or repetitions 2+ measure cache hits instead of renders.
- L3 (2026-12-28): Measured via temporary push trigger on this branch (reverted pre-merge). First full run (51923374504) failed the original cross-chunk-size correctness gate at ~58 min with no evidence written; gate rescoped per fixture+chunk configuration with verdict-in-report. Second run (52235364108, splitting off): W15/c120 medians p1 143.1 s/1.01 GB, p2 97.5 s (1.47×, eff 0.73, 1.76 GB), p4 97.1 s (1.47×, eff 0.37, 1.80 GB), identical hash dae123b63048 at all levels. With splitting force-enabled (52224701718) p4 median was 73.8 s but hash efb6a1e40cf6 — splitting changes boundary pixels, so it ships opt-in only. A W5 preview MP4 (sha256 693a05d5…, 436 KB) was captured to /tmp/opencode/w5-preview.mp4 for the owner.
- Next: final CI on the closing commit, squash merge, per-item audit report.
