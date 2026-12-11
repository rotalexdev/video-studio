# Parity: usage (T45) — Phase 6 tool port

Objective: port legacy `scripts/uso.py` (platform usage stock tracker measured from disk artifacts) to Kotlin behind `video-studio usage [--legacy <payload>] [--gate] [--json]`, with per-package stock figures and totals matching the legacy definitions.
Branch: `feat/parity-usage`.
Test runner: Gradle + CI only.

## Specs

S1. **Per package** (dirs under `salidas/` holding `manifest.json`, sorted by name): beats = `audio.per_beat` entries; unique syntheses = `audio/cache.json` entries (0 when absent); audio seconds = Σ `duracion_s` rounded to 1 decimal; audio bytes/files = recursive stock of `audio/` (cache.json included, like the legacy); render frames = Σ `frames`; render bytes = `render.mp4` size or 0; covers/posters/publish = recursive bytes+counts of each dir.
S2. **Web stock:** queries per radar run = Σ `por_cuenta` lists + `generales` from `radar/consultas.yml` (missing/malformed → 0); snapshots = `radar/*_resultados.json` count; verifier runs = `reportes/verificacion-*.json` count; estimated radar searches = queries × snapshots.
S3. **Totals:** sums per legacy definitions; MB = bytes/1048576 rounded to 1 decimal; `fails`/`warnings` always 0 and `--gate` always passes with the informative GATE line.
S4. **Degradation deviation:** malformed manifests are skipped (legacy crashes); malformed cache counts as 0 entries.
S5. No regressions: full build matrix, parity and acceptance stay green.

## Tasks

| ID | Specs | Route | Status | Evidence |
|---|---|---|---|---|
| T1 | S1–S4 | inline | done | `UsageTracker` + domain models + unit tests (stock, totals, malformed skip, empty payload, mb rounding) |
| T2 | S5 | inline | done | `usage` command wired in `Main.kt` |
| T3 | S5 | inline | done | PR #90 squash `636d5f4`; main CI 48864366430 success |

## Log

L1 (assistant): Fourth Phase 6 parity unit. Also closes `parity-calendar.md` T3 (PR #88, main CI 48852362925 success) and records retention PR #89 merge state pending its main CI.
