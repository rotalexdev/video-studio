# Publish kit (Phase 3, T8)

Objective: Add `publish kit` generating the legacy T8 publish artifacts (per-platform captions + `publish-kit.json`) from a script, its account publication data, and its package manifest.
Branch: `feat/publish-kit`.
Delivery strategy: `ask-on-risk`.
Test runner: Gradle `test` (JUnit 5 + `kotlin.test`) via GitHub CI only; no toolchain is installed or run on the recovery machine.

## Specs

S1. "`publish_kit.py` | T8 | Publishing kit | `core/publish` + `cli publish kit` | 3/6 | Captions, hashtags, schedule." The builder never invents copy: hook (first beat `on_text`/`voz`), cuerpo (first sentences of the `dato*` and `verdad*` beats when present), and CTA (first sentence of the last beat) come from the script; hashtags, schedule, and caption tone come from the account `Publication`; covers are the sorted `posters/*.png` names of the package.
S2. Platform captions mirror the legacy shapes exactly: TikTok = hook on-text line + cuerpo + CTA + hashtags (2200-char limit); Reels = hook voice line + cuerpo + CTA with the legacy appended sentence + hashtags (2200); Shorts = title (hook on-text/voice truncated to 100 chars) + description (cuerpo + CTA + hashtags). Exceeding a caption limit fails the build naming the file and its length.
S3. Schedules stagger by 30 minutes from the account schedule (default `09:00`): TikTok at the base time, Reels +30 m, Shorts +60 m, wrapping at midnight (`hhmm_plus` port).
S4. The package is found by script SHA-256 among `salidas/*/manifest.json` `guion.sha256` (legacy `paquete_por_sha`); `durationS` comes from the manifest `timeline.duracion_s`. No matching package fails the command with exit `1`. CLI: `publish kit <script.yaml> --salidas <dir> [--out-dir <dir>] [--json]`; output defaults to `<package>/publish/` and writes `caption-tiktok.txt`, `caption-reels.txt`, `caption-shorts.txt`, `publish-kit.json`. Publication data comes from the workspace account store by script account (missing account/publication falls back to the legacy defaults: schedule `09:00`, no hashtags).
S5. No build runs on the recovery machine (see Engram `policy/no-installs-this-machine`); verification is GitHub CI `gradlew build` on Ubuntu and Windows. Continuation is standing instruction: "Hazlo, seguí y no pares a menos que sea necesario" (2026-12-07).

## Tasks

| ID | Spec | Route | Status | Evidence |
|---|---|---|---|---|
| T1 | S1–S3 | inline | completed | `PublishKitBuilder` + domain kit types (commit `483b5bf`) |
| T2 | S4 | inline | completed | `publish kit` CLI + README (commit `483b5bf`) |
| T3 | S1–S5 | inline | completed | RED run `47883637791`; GREEN run `47884972778` Ubuntu+Windows at `483b5bf` |

## Log

L1 (user, verbatim, 2026-12-07): "sigue" — continue Phase 3 under the standing instruction "Hazlo, seguí y no pares a menos que sea necesario".
L2 (assistant): Read the legacy contract end to end: `publish_kit.py` (211 lines; `build_kit()` caption shapes, 2200/100 char limits, 30-minute stagger, checklist) and the golden artifacts in `salidas/stat-rush-feroz/publish/` (three caption files + `publish-kit.json` with version/slug/sha/cuenta/estilo/tema/duracion/archivos/plataformas/hashtags/tono/checklist). Canonical inputs already exist in Kotlin: `Script` (reader), `Publication` (schedule/captionTone/hashtags from the account store), and package manifests on disk. The legacy kit `slug` is `slug_of(guion filename)`, preserved here via the shared slug rule even when the package folder name differs.
L3 (assistant): Tests-first commit observed RED in CI run `47883637791` (unresolved `PublishKitBuilder`). Implementation in `483b5bf`; GREEN: CI run `47884972778`, `gradlew build` success on Ubuntu and Windows. Tests pin the three caption shapes verbatim (hook on-text vs voice, cuerpo from dato first sentence, CTA first sentence, reels appended sentence), midnight-wrapping schedules, publication defaults, the 2200-char rejection naming the file, and package-by-SHA lookup. No local build was run per `policy/no-installs-this-machine`.
