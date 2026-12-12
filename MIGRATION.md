# Migration guide: legacy Python farm → video-studio (Kotlin)

This project is a full rewrite of the Python/Node `colab-farm` stack
with 1:1 behavior parity (PLAN §16.2 maps every legacy script to its
Kotlin replacement). This guide covers data migration and the
behavioral differences an operator must know. The per-tool table
with rule ids and thresholds lives in PLAN.md §16.2; the operations
manual regenerates from the CLI itself (`video-studio manual --write`).

## Data migration

1. **Accounts first.** The canonical store uses English YAML keys;
   the legacy payload (`cuentas.yml`, `biblias/`, `series/`) is a
   read-only import source:

   ```bash
   video-studio init --legacy <payload-root>     # workspace + imported accounts
   # or, into an existing workspace:
   video-studio account import --legacy <payload-root>
   ```

   Legacy Spanish keys (`voz`, `receta`, `banda`, `publicacion`,
   `max_palabras`, …) are mapped by the importer; legacy files are
   never modified. Exports are canonical bundles only — if the old
   tools must keep running during the transition, keep the legacy
   payload untouched as the read-only source it already is.

2. **Scripts:** the legacy script reader accepts the Spanish-key
   YAML (`estilo`, `cuenta`, `voz`, `t_in`, `t_out`, …) directly, so
   existing `guiones/*.yaml` keep working with `script validate`,
   `render *`, `pacing`, `broll` and friends without conversion.

3. **Reports:** most tools print to stdout/`--json` instead of
   writing `reportes/*.md|json` (board/status/pacing/calendar/…).
   Tools whose purpose is a file still write it: `snapshot`,
   `bio`, `campaign`, `mediakit`, `script ab`, `script adapt`,
   `verify claims` (per-script JSON), `pipeline` (state for
   `--resume`). The board reads legacy report files from
   `reportes/` when present, exactly like before.

## Behavioral differences worth knowing

- **Pipeline executes in-process.** `pipeline daily` runs the real
  stages (no subprocess-per-tool). `--strict` stops at the first
  failure, `--resume` skips steps that passed in the previous run
  (state in `reportes/pipeline.json`), `--silent` is the cron mode.
  `--dry-run` still prints the plan only.
- **WebApp delivery:** `serve` never compiles the frontend. It uses
  a local dev build when present, else a verified download from the
  matching GitHub Release (sha256 against the release
  `checksums.txt`), cached per version under
  `~/.cache/video-studio/webapp/`. Offline launches fall back to
  the cache; the API runs without a bundle.
- **Render binaries are external:** `fast-compose` and `ffmpeg` are
  detected by `doctor`, not bundled. Real-binary verification runs
  in CI's acceptance job.
- **TUI:** `video-studio tui` renders the Mosaic dashboard on
  interactive terminals and the identical Mordant plain text with
  `--no-tui` (also automatic on non-TTY). Actions also run
  headlessly: `tui --action cancel-job --job <id>`.
- **Deterministic reports:** snapshot/mediakit/bundle outputs are
  byte-reproducible from the same inputs (fixed timestamps).
- **Exit codes** follow one table (PLAN §10.3): 0 ok, 1 gate
  failure, 2 usage errors, 5 configuration errors.

## Cutover checklist

1. Install a release asset (app image or fat jar) and run
   `video-studio doctor` — green on Linux amd64/arm64 and Windows.
2. `init --legacy <payload>` (or `account import --legacy`), then
   `account list` to confirm the accounts landed.
3. `video-studio board --gate` and `video-studio status` against
   the legacy payload — findings must match the old tablero/tanda.
4. `video-studio pipeline daily --dry-run`, review the plan, then
   run it for real; keep `--strict` on for the first week.
5. Point the cron at `pipeline daily --silent` and confirm
   `reportes/pipeline.json` advances across runs (feeds `--resume`).
6. Regenerate the operator manual once:
   `video-studio manual --write` → `fabrica-guiones/manual/OPERACION.md`.
