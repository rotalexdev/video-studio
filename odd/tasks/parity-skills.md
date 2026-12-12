# Parity: skills utilities (check_zips / restore_skills / armar_zip) — Phase 6 port

Objective: port the three legacy skill-sync utilities to Kotlin behind `video-studio skills check`, `video-studio skills restore [--check] [--build <name>]`, and `video-studio package bundle`, with hash comparison, idempotent restore and deterministic bundle semantics matching the legacy tools.
Branch: `feat/parity-skills`.
Test runner: Gradle + CI only.

## Specs

S1. **Check:** for every `download/<name>.zip` with a `skills/<name>/` dir, compare sha256 trees (single common root segment in the zip stripped): only-in-zip, only-in-dir and different paths (12-line previews with overflow counts) plus identical counts. Zips without a dir are reported skipped.
S2. **Restore:** rewrite out-of-sync skill dirs from their zips (stale files removed, contents written, `.py/.sh/.mjs` made executable where POSIX perms exist); `--check` reports without writing; `--build <name>` re-packages a skill dir first (fixed 2026-01-01 timestamps, previous entry order preserved, new entries appended sorted). Idempotent: in-sync skills are untouched.
S3. **Bundle (`package bundle`):** builds `download/colab-farm-todo-en-uno_<date>.zip` from the legacy roots (worklog, scripts, skills/colab-farm, fabrica-guiones, download) with the legacy exclusions (path segments, the duplicate render file, `.pyc/.pyo`), LEEME first when present (tolerated when missing — deviation), the destination zip itself excluded, then a CRC verification pass with per-section counts. External unix attributes are not written (Java ZipEntry has no setter in this toolchain — documented deviation; entry order and timestamps remain deterministic).
S4. No regressions: full build matrix, parity and acceptance stay green.

## Tasks

| ID | Specs | Route | Status | Evidence |
|---|---|---|---|---|
| T1 | S1–S3 | inline | done | `SkillsSync` + domain models + unit tests (compare/root-strip, restore, build order/timestamps, pairing, bundle exclusions/LEEME/CRC, missing-roots tolerance) |
| T2 | S1–S3 | inline | done | `skills check/restore` + `package bundle` commands wired in `Main.kt` + manual inventory entries (M1-exempt sync utilities) |
| T3 | S4 | inline | done | PR #107 squash `0b9a480`; main CI 48920247499 success |

## Log

L1 (assistant): Twenty-first Phase 6 parity unit (three legacy utilities in one PR — shared zip-tree core). Also closes `parity-dubplan.md` T3 and `parity-broll.md` T3 once their main CIs are confirmed green.
