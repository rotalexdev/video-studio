# Studio jobs API completion (idea 43): list, cancel, bounded queue

Branch: `feat/studio-jobs-list-cancel` from `main@ee93338`. One PR, merged before the rate-limit PR. Test runner: `./gradlew :studio:server:test` (JUnit Jupiter, `testApplication`). Delivery: single PR (subject-only commits, empty body).

## Specs

S1: `GET /api/jobs` token-required, `status` ∈ queued|running|done|failed|cancelled else 400, `limit` 1..500 default 100 else 400, newest-first by `createdAt` desc with `id` desc tie-break, same `StudioJob` shape, unreadable files skipped in list only.
S2: `POST /api/jobs/{id}/cancel` token-required, 200 + final job always (idempotent), 404 unknown, 400 malformed id, never 204.
S3: Cancel queued never invokes the runner; cancel running cooperative via progress callback `JobCancelledException`, final writes never overwrite persisted `cancelled`; SSE terminates on cancelled; persisted cancelled never re-enqueues.
S4: Bounded queue: cap counts waiting jobs only, atomic admission under one lock, `503` + `ApiError("job queue full: N queued (max M)")` + `Retry-After: 30`, nothing persisted on rejection; recovery bypass over cap; CLI `--max-queued-jobs` default 32 validated >=1; in-memory counter initialized from persisted queued.
S5: `StudioJob` gains `CANCELLED`, terminal includes it, `createdAt: Long = 0` set at submit from injected clock; legacy job.json loads.
S6: Typed client in `:shared` listJobs/cancelJob with MockEngine tests; CLI wiring + startup echo; API docs updated in same PR.
S7: Existing jobs/queue tests stay green unmodified in intent; goldens untouched; baselines do not grow.

## Tasks

- T1 | S5,S1,S2,S3,S4 | RED tests in studio/server tests (§2.6 items 1-10) | inline | pending
- T2 | S5,S3,S4 | StudioJobs: createdAt/clock, cancel, lock, admission counter, recovery | inline | pending
- T3 | S1,S2,S4 | Routes list/cancel/503 + StudioServer threading | inline | pending
- T4 | S6 | shared client + tests, CLI flag + echo, docs | inline | pending
- T5 | S7 | lint local, CI green, PR | inline | pending

## Log

L1: Owner prompt batch 3 (idea 43 then 44, sequential PRs, RED first, CI evidence, no new deps, no rootLibs touch, never restore card-3d-motion skill, subject-only commits with empty PR bodies per standing owner rule).
