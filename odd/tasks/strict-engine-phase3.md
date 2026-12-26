# Strict render engine — Phase 3: content cache (action cache + CAS)

Branch: `feat/strict-engine-phase3` from `main` @ `513c3ce`. Delivery: one PR, squash, empty body. No local Gradle (owner rule); local checks ktlint/detekt CLIs only, CI on exact head is authority.

## Specs

- S1 Action cache + CAS: chunk key = hash of canonical IR for the range (frames in range + adjacent prev/next cue descriptors, which is exactly what the renderer consults — full-scene embedding per FramesGenerator), theme hash, card-source hash, fast-compose binary hash, font identity hash, resolution px, rational fps, pixel format, seed factor, engine version, preset ABI version, encoder config label (null for PNG chunks). Every factor changing must change the key (tested per factor).
- S2 Interval invalidation: editing one beat re-renders only chunks whose IR changed (range ± adjacent context); final assembled hash after an edit must equal a clean render's hash. Theme change invalidates all configurations; density/card-code/binary changes invalidate correctly, never stale.
- S3 Early cutoff by own hash (identical chunk content already in CAS is never rewritten; identical PNG blobs stored once), atomic CAS writes (temp + rename), hash verified on read (corrupt entry = miss + eviction), disk quota with LRU eviction, pinning for active jobs, GC from live manifests, cache deletable entire without losing correctness (tested).
- S4 Phase 1 package-local resume stays the first hit source; CAS is consulted across packages (CLI/server wiring sets the cache dir under the workspace; tests inject seams). No new dependency, no cards/goldens touched, baselines never grow.

## Tasks

- T1 (S1) `ChunkCache.kt`: key factors + canonical IR + key computation; `ChunkContentCache` store (blobs by content hash, chunk manifests, atomic writes, verified reads, quota/LRU, pins, GC). Route: inline. Risk: item 5-adjacent (new cache under workspace `cache/renders/`, deletable; no existing data mutated) — recorded as Risk: none because the cache is fully reconstructible and bypassable.
- T2 (S2,S4) Wire into `RenderVideoService` via `RenderSeams` (contentCacheDir/engine/abi/seed/encoder seams; secondary workspace constructor enables CAS), pinning during render, CAS hit materializes chunk + Phase 1 resume metadata. Route: inline.
- T3 (S1-S3) Tests: key factor invalidation per factor, CAS put/get/corrupt/quota-LRU/pin/GC/delete-all unit tests, service-level edit-interval test (final hash == clean render), theme/binary invalidation, cross-package hit. Docs: PLAN §13.8c. Route: inline.

## Log

- L1 (2026-12-26, user verbatim, Phase 3 excerpt): "Action cache + CAS: chunk key = hash of canonical IR for the range, asset/font hashes, resolution, rational fps, pixel format, seed, engine + preset ABI version, encoder config if chunk is encoded. Missing factor in key = silent wrong frames: test each factor invalidates. Interval invalidation: nodes declare active `[startFrame,endFrame)`; editing one beat re-renders only intersecting chunks. Gate: final hash == clean render with the edit. Theme change invalidates all; density/card-code/binary change invalidates correctly, never stale. Early cutoff for expensive intermediates by own hash. Atomic CAS writes (temp + rename), hash verified on read, disk quota with LRU eviction, pinning for active jobs, GC from live manifests. Cache deletable entire without losing correctness; test that."
- L2 (2026-12-26): Renderer consultation verified in code: every chunk embeds the full-scene cue list (FramesGenerator.kt:12-20) and resolves prev/next/continuity/crossfade from original bounds — so the range IR includes adjacent cue descriptors; editing a beat can therefore also invalidate a boundary neighbor whose crossfade inputs changed, and only those. Phase 2 measured that pixel hashes differ per chunk size, so CAS entries are per chunk-size key (never shared across sizes).
- Next: implement T1-T3, local checks, PR, CI, merge.
