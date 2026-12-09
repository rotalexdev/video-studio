# Studio parity: Playwright harness + batch 1 (boot / i18n / auth) (Phase 4)

Objective: start the legacy parity program (§14.7) — a Playwright suite in CI driving the real served shell against the real backend, porting the legacy `qa_studio.py` checks in batches as the corresponding UI surfaces land.
Branch: `feat/studio-parity`.
Test runner: Playwright (Chromium) in a dedicated Ubuntu CI job; locally nothing is installed.

## Legacy inventory (qa_studio.py, 1090 lines, `ck()` checks)

Sections found: boot + package load (myth-tear fixtures, screenshots), cue edits (text, window swap, hide, stack, edge drag via `setCue`), audio T1 (per-beat clips, retiming follow, free/repin, lane DOM), mixdown determinism (OfflineAudioContext RMS + byte-exact), stage determinism, video export + manifest/hash verification, undo/redo history (T3, cap 50, keyboard), autosave IndexedDB (T3, sha-guard), per-account recipes (T4: theme + retiming + stacking, single-step undo), soundtrack band (T7: loop/ducking/SFX deterministic mixdown), platform preview safe-zones (T20, exact px/% overlays). Most of these target editor surfaces that do not exist in either current shell yet; they port batch-by-batch as those surfaces land.

## Specs

S1. **Harness.** `parity/` holds a pinned `@playwright/test` setup (Chromium, workers=1, base URL `http://127.0.0.1:18080`). A dedicated Ubuntu CI job installs Node 22, builds `:cli:installDist` + `:studio:web:build`, starts the real server from the checkout root with token `parity-token`, installs Playwright Chromium, and runs the suite. The job is named `parity` and uploaded artifacts (report/traces/server log) are retained on failure.

S2. **Batch 1 — boot and engines.** Page loads with title `Video Studio`; `#engines-status` eventually reports the vendored engines (`CueLib 35 cards`, M3Kit, CaptionKit, PosterKit, GuionStyles) loaded from the distribution manifest.

S3. **Batch 1 — i18n.** `es-AR` context renders Spanish (`Proyectos`, `Token de acceso`); `en-US` renders English; clicking ES persists (`localStorage studio.lang`) so a reload stays Spanish under an English locale (persisted override wins, §14.4).

S4. **Batch 1 — token flow.** Fresh context shows the token-required message; a wrong token shows the rejected message; the correct token loads the empty-projects state.

S5. No other changes: existing jobs (build matrix, acceptance) are untouched in behavior; parity runs only in its own job.

## Tasks

| ID | Specs | Route | Status | Evidence |
|---|---|---|---|---|
| T1 | S1–S4 | inline | completed | Harness + batch 1 (5 checks); dedicated `parity` CI job |
| T2 | S1–S5 | inline | completed | CI green `48426373131` (parity + build matrix + acceptance); PR; merge on green |

## Log

L1 (user): "Bueno" — approving the parity front as the next step after the webApp distribution switch.

L2 (assistant): Scope is deliberately the harness plus the surface that already exists (boot/engines/i18n/auth). Editor-surface checks (timeline edits, audio lane, mixdown, recipes, soundtrack, safe zones) port in later batches as those UIs land in the CMP shells; the legacy suite itself needs the legacy single-file studio and myth-tear package fixtures, so batches are re-expressed against the new API/shells rather than transliterated.

L3 (assistant): GREEN `48426373131`. The harness immediately earned its keep — three real shell bugs found and fixed: `main()` never launched engine loading on first boot (only the language-switch path did); `RequestInit(headers = ...)` throws in browsers (dictionary types cannot be constructed — now built as an object literal), which had silently turned wrong-token `401`s into the generic load-failed message; and the engines summary called a nonexistent `CueLib.cards()` (real API: `CueLib.list()`/`registry`). The probe in the boot test now also guards manifest/script loading directly.
