# Strict render engine — Phase 5: encode path, chosen by measurement

Branch: `feat/strict-engine-phase5` from `main` @ `4f57054`. Delivery: one PR, squash, empty body. No local Gradle (owner rule); measurement via temporary CI bench trigger (reverted pre-merge), like Phase 4.

## Specs

- S1 Implement and measure both encode paths: (a) single rawvideo pipe streaming to ffmpeg — one writer, strict frame order, async stderr drain, broken pipe = job failure; (b) per-chunk closed-GOP segments cached in the Phase 3 CAS (keyed by chunk key + encoder config label) and concatenated. Same preset/CRF/GOP/threads across paths; report time, bitrate, seam quality cost, disk bytes.
- S2 Pixel format decision measured: NV12 (writer-converted) vs RGBA rawvideo traffic and conversion cost; alpha-capable declared formats per path.
- S3 Pick the winner with the numbers in the PR (PLAN §13.11 addendum + audit report); delete or gate the loser explicitly. No silent quality degradation in final render (decoded-frame comparison at seams measured).

## Tasks

- T1 (S1) `FfmpegEncoder.encodeStreaming`: rawvideo pipe (rgba / nv12 writer conversion via ImageIO decode), one writer thread in strict order, stderr drain thread, broken pipe or nonzero exit = `IllegalStateException`, process factory seam for tests. Route: inline. Risk: none (new method, sequence path untouched).
- T2 (S1) `FfmpegEncoder.encodeSegments` + CAS segment storage (`segment-<labelHash>.mp4` + sha sidecar in the chunk's CAS dir, verified on read): per-chunk closed-GOP (keyint 60) segment encodes, concat-copy mux with narration. Service wiring via `seams.encodePath` (SEQUENCE default until measurement). Route: inline.
- T3 (S2) Bench `--encode-path {sequence,stream-rgba,stream-nv12,segments}`; unit tests (argv contracts, broken pipe, segment cache hit/miss/corrupt, service dispatch). Route: inline.
- T4 (S1-S3) Temporary CI measurement (W5 × paths × protocol reps + ffmpeg PSNR seam comparison vs sequence control); pick winner, set default, delete or gate losers, PLAN/odd-log recording. Route: inline.

## Log

- L1 (2026-12-26, user verbatim, Phase 5 excerpt): "Implement and measure both: (a) single rawvideo pipe streaming to ffmpeg —one writer, strict order, async stderr drain, broken pipe = job failure— and (b) per-chunk closed-GOP segments cached in CAS and concatenated. Same preset/CRF/GOP/threads; report time, bitrate, quality cost at seams, disk bytes. Pixel format decision measured: NV12/YUV420p vs RGBA/BGRA traffic and conversion cost on the target hardware. Alpha needs RGBA; declare per path. Pick the winner with the numbers in the PR; delete or gate the loser explicitly. No silent quality degradation in final render."
- L2 (2026-12-28): Current encoder is single-pass PNG-sequence (FfmpegEncoder.kt, libx264 medium CRF18 GOP60, no -shortest since Phase 1). Phase 3 CAS keys already carry an encoder label factor (encoderConfigLabel seam, null for PNG chunks), so segment caching keys on chunkKey+label without disturbing PNG entries. Bench services disable CAS (cold reps), so segment timing in bench is encode cost, not cache luck.
- Next: implement T1-T3, local checks, PR, CI, T4 measurement, winner + cleanup, merge.
