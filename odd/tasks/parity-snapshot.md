# Parity: snapshot (T37) — Phase 6 tool port

Objective: port legacy `scripts/snapshot.py` (deterministic package snapshots with create/list/restore/purge and the S0/S1/S2 gate) to Kotlin behind `video-studio snapshot [--legacy <payload>] [--crear <slug|todos>] [--con-render] [--listar] [--restaurar <zip>] [--slug <dest>] [--purgar <n>] [--gate] [--json]`.
Branch: `feat/parity-snapshot`.
Test runner: Gradle + CI only.

## Specs

S1. **Create:** snapshot of `salidas/<slug>/` requires `manifest.json`; carries the legacy included files + `audio/posters/covers/publish` dirs (`.DS_Store` excluded), plus `render.mp4` only with `--con-render`. Zip entries are `<slug>/<relative>` in legacy order with the fixed 1980-01-01 timestamp, DEFLATED and 0644 external attributes, so recreation is byte-identical. Name `<slug>-<YYYY-MM-DD>.zip` (same-day replaces).
S2. **Verify/restore:** a healthy zip opens, passes CRC reads and contains a `<slug>/manifest.json`. Restore strips the slug segment (or `--slug` destination) and writes under `salidas/<dest>/`. Intentional hardening deviation: entries escaping the destination are refused (legacy writes them).
S3. **Purge:** keeps the last N zips per slug (name order), deleting the rest; when N ≥ count nothing is deleted (legacy condition preserved, including N=0 deleting nothing).
S4. **Gate:** `S0-sin-dir` AVISO without `snapshots/`; `S1-sin-snapshot` AVISO per package with no snapshot; `S2-roto` FAIL per broken zip. `--listar` prints verdicts before the gate evaluation; `--restaurar` short-circuits like the legacy tool.
S5. No regressions: full build matrix, parity and acceptance stay green.

## Tasks

| ID | Specs | Route | Status | Evidence |
|---|---|---|---|---|
| T1 | S1–S4 | inline | done | `SnapshotManager` + domain models + unit tests (determinism, exclusions, restore round-trip, traversal refusal, verify, purge, gate) |
| T2 | S4 | inline | done | `snapshot` command wired in `Main.kt` |
| T3 | S5 | inline | done | PR #92 squash `a02803f`; main CI 48882057781 success |

## Log

L1 (assistant): Sixth Phase 6 parity unit. Also closes `parity-usage.md` T3 (PR #90; main CI 48864366430 success) and records series PR #91 merge pending its main CI.
