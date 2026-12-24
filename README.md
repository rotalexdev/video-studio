# video-studio

Kotlin/JVM rewrite of the Colab-Farm video pipeline. The full product
specification lives in [PLAN.md](PLAN.md).

This repository has Phases 0–6 complete (scaffold through full legacy
parity and the executing pipeline) and Phase 7 (hardening and release)
in progress; see "Status" below.

## Requirements

- JDK 21 (the Gradle daemon toolchain in `gradle/gradle-daemon-jvm.properties`
  also targets 21).
- The checked-in Gradle 9.6.1 wrapper. Do not install a separate Gradle.

## Build

Windows (PowerShell, from the repository root):

```powershell
.\gradlew.bat build
```

Linux/macOS:

```bash
./gradlew build
```

The build compiles the modules, runs the tests, and produces the CLI
distribution.

The application version reported by `version` and `doctor` comes from
the single `appVersion` property in the root `gradle.properties`
(currently `0.5.0-SNAPSHOT`, the in-progress marker after `v0.4.0`).
A plain build always embeds that snapshot value; only a release build
overrides it (`-PappVersion=<version>`).
Release numbers are computed automatically from Conventional Commits
with the repo-owned `scripts/next-version.sh` (see "Releases" below).

## Run the CLI

Windows:

```powershell
.\gradlew.bat :cli:run --args="init"
.\gradlew.bat :cli:run --args="version"
.\gradlew.bat :cli:run --args="doctor"
.\gradlew.bat :cli:run --args="account list"
```

Linux/macOS:

```bash
./gradlew :cli:run --args="init"
./gradlew :cli:run --args="version"
./gradlew :cli:run --args="doctor"
./gradlew :cli:run --args="account list"
```

Validate every cross-reference of a legacy payload (D1–D8: series, vault
manual, bios, dubs, metric slugs, calendar plan, package manifests):

```bash
./gradlew :cli:run --args="doctor --legacy /path/to/fabrica-guiones"
./gradlew :cli:run --args="doctor --legacy /path/to/fabrica-guiones --gate"
./gradlew :cli:run --args="doctor --legacy /path/to/fabrica-guiones --json"
```

Without `--legacy`, `doctor` keeps the Phase 0 environment checks. A missing
payload exits with code `5`; `--gate` exits with code `1` when any reference
finding exists.

`gradlew :cli:run` uses the Gradle daemon JDK. The installed scripts under
`cli/build/install/cli/bin/` use `JAVA_HOME` (or `java` on `PATH`), so point
`JAVA_HOME` at a JDK 21 when running them directly.

## Accounts

Accounts are **N, zero by default**. A fresh checkout has an empty `accounts/`
directory and the CLI reports zero accounts; it never invents sample data.
Tests create accounts only inside temporary directories.

Canonical layout:

```text
accounts/<id>/
  account.yml
  bible.yml
  series/<series-id>.yml
```

Initialize a workspace in the current directory (creates `accounts/`):

```bash
./gradlew :cli:run --args="init"
./gradlew :cli:run --args="init --legacy /path/to/fabrica-guiones"
```

Create and inspect an account:

```bash
./gradlew :cli:run --args="account add demo --label Demo"
./gradlew :cli:run --args="account list"
./gradlew :cli:run --args="account show demo"
./gradlew :cli:run --args="account validate demo --gate"
```

Export and import:

```bash
./gradlew :cli:run --args="account export demo --out build/demo.zip"
./gradlew :cli:run --args="account import build/demo.zip"
```

Legacy `cuentas.yml` import maps `cuentas.yml`, `biblias/`, and `series/` into
the canonical English store and never mutates the source:

```bash
./gradlew :cli:run --args="account import --legacy /path/to/fabrica-guiones"
./gradlew :cli:run --args="account import --legacy /path/to/fabrica-guiones --force"
```

## Scripts

Validate a script file against its style (temporal coverage, hook, duration,
CTA, voice density, sentence length, hygiene, and b-roll):

```bash
./gradlew :cli:run --args="script validate <file.yaml>"
./gradlew :cli:run --args="script validate <file.yaml> --gate"
./gradlew :cli:run --args="script validate <file.yaml> --json"
```

Script files use the legacy shape (`estilo`, `cuenta`, `duracion`, `voz_wpm`,
`beats[]` with `t_in`, `t_out`, `on_screen`, `voz`, `broll_cue`); the reader
maps them to the canonical domain model without modifying the files. Missing
or malformed files exit with code `5`; `--gate` exits with code `1` when any
check fails.

Scan scripts against the conservative word list (71 terms; optional publish
captions under `<salidas-dir>/<slug>/publish/`):

```bash
./gradlew :cli:run --args="script lint <scripts-dir-or-file>"
./gradlew :cli:run --args="script lint <scripts-dir> --captions <salidas-dir> --gate"
./gradlew :cli:run --args="script lint <scripts-dir> --words <wordlist.yml> --json"
```

Findings carry a `blocking` or `soft` severity and a suggested replacement;
`--gate` fails only on blocking findings. The bundled list is the legacy
`palabras_prohibidas.yml`; `--words` accepts an external list in the same
shape.

Lint scripts against the bibles of their accounts in the workspace store:

```bash
./gradlew :cli:run --args="bible lint <scripts-dir-or-file>"
./gradlew :cli:run --args="bible lint <scripts-dir> --account <id> --gate"
./gradlew :cli:run --args="bible lint <scripts-dir> --json"
```

`bible lint` runs the nine legacy bible checks per script (greeting hook,
forbidden phrases, avoided vocabulary, treatment, sentence length and
average, CTA pattern, numbered data beats, and number sources). A script
whose account is not in the store reports a single failing `account` check.

Show the 9-block board aggregated from disk reports (matrix, series, datos,
vault, radar, protection, production, metrics, and the T26–T45 layer):

```bash
./gradlew :cli:run --args="board --legacy /path/to/fabrica-guiones"
./gradlew :cli:run --args="board --legacy /path/to/fabrica-guiones --gate"
./gradlew :cli:run --args="board --legacy /path/to/fabrica-guiones --json"
```

Without `--legacy`, the board reads the workspace root. Missing reports
degrade to the legacy "no report" state; `--gate` exits with code `1` when
open FAIL findings exist.

Show the tanda status: every script classified against its package manifest
by slug or by SHA-256:

```bash
./gradlew :cli:run --args="status --legacy /path/to/fabrica-guiones"
./gradlew :cli:run --args="status --legacy /path/to/fabrica-guiones --json"
```

`status` exits with code `1` when any script is pending (no package or stale
SHA). Without `--legacy`, it reads the workspace root.

Preview the pipeline plan (dry-run; the default is pre-render + daily):

```bash
./gradlew :cli:run --args="pipeline --dry-run"
./gradlew :cli:run --args="pipeline pre-render --dry-run --legacy /path/to/fabrica-guiones"
./gradlew :cli:run --args="pipeline weekly --dry-run --json"
```

Each step is marked `available` (already ported: `script lint`, `bible lint`,
`doctor --legacy`, `board`, `status`) or `planned`. With zero accounts the
plan exits with code `5` and a hint to add or import an account. Real
pipeline execution is not available yet and exits with code `5` naming the
individually available tools.

## Audio (Phase 2 foundations)

List the bundled model catalog (roles, candidates, providers):

```bash
./gradlew :cli:run --args="audio models"
./gradlew :cli:run --args="audio models --catalog <models.yml> --json"
./gradlew :cli:run --args="voice list"
./gradlew :cli:run --args="voice show em_alex"
./gradlew :cli:run --args="voice test em_alex"
./gradlew :cli:run --args="audio tts --voice em_alex --text \"Hola mundo\" --out build/hola.wav"
```

`audio tts` synthesizes through the mock provider behind the verified
audio cache (`<workspace>/cache/audio` by default; `--cache-dir` overrides,
`--no-cache` bypasses). Unknown voices exit with code `5`. With
`--provider zai` it instead runs the legacy `z-ai tts` CLI (resolved from
`ZAI_BIN` or PATH; missing binary exits `5`) behind the same cache. With
`--provider audiocpp --family <family> --model-path <path>` it runs the local
`audiocpp_cli` (resolved from `AUDIOCPP_CLI` or PATH) the same way. The HTTP
providers `--provider audiocpp-server --model <id>` (default
`http://127.0.0.1:8080`) and `--provider openai` (`OPENAI_BASE_URL` or
`https://api.openai.com/v1`, key from `--api-key-env`, default
`OPENAI_API_KEY`) post to the OpenAI-shaped speech endpoints behind the
same cache.

```bash
./gradlew :cli:run --args="audio doctor"
./gradlew :cli:run --args="audio doctor --json"
```

`audio doctor` probes hardware (OS/arch, cores, RAM, audio.cpp devices when
available) and reports catalog provider presence (binary found on PATH or
configured endpoint/token env). It is informational and always exits `0`.

Install an audio.cpp model package (runs `audiocpp_model_manager install`;
with `--spec` every listed file is SHA-256 verified after install):

```bash
./gradlew :cli:run --args="audio install <package-id> --models-root models"
./gradlew :cli:run --args="audio install <package-id> --models-root models --spec spec.json --json"
```

Transcribe a WAV through any ASR-capable provider (`zai`, `audiocpp`,
`audiocpp-server`, `openai`):

```bash
./gradlew :cli:run --args="audio asr speech.wav --provider zai"
./gradlew :cli:run --args="audio asr speech.wav --provider openai --model whisper-1 --json"
```

Missing input or provider configuration exits with code `5`; a provider
failure exits with code `1`.

Benchmark a TTS provider (wall time, duration, and RTF per run; provider is
called directly, bypassing the cache):

```bash
./gradlew :cli:run --args="audio bench --voice em_alex --text \"Hola mundo\" --runs 3"
./gradlew :cli:run --args="audio bench --provider zai --voice em_alex --text \"Hola mundo\" --json"
```

Align known text to a WAV (`mock` splits evenly over the measured duration;
`audiocpp-server` posts to `/v1/audio/alignments`):

```bash
./gradlew :cli:run --args="audio align speech.wav --provider mock --text \"Hola mundo\""
./gradlew :cli:run --args="audio align speech.wav --provider audiocpp-server --model qwen3-align --text \"Hola mundo\" --json"
```

Missing input or provider configuration exits with code `5`; a provider
failure exits with code `1`.

The audio foundations (ports, catalog, legacy voice profiles, deterministic
mock TTS, and the verified audio cache) live in `core/engine`. No model or
binary is downloaded by these commands except `audio install`, which runs
the configured model manager.

Run package audio QA over `salidas/` manifests and per-beat WAVs (integrity,
truncation, abrupt cuts, clipping; operator exceptions in
`reportes/qa_audio_excepciones.yml` downgrade FAILs to ACCEPTED):

```bash
./gradlew :cli:run --args="qa audio --legacy /path/to/fabrica-guiones"
./gradlew :cli:run --args="qa audio --legacy /path/to/fabrica-guiones --all --gate"
./gradlew :cli:run --args="qa audio --legacy /path/to/fabrica-guiones --json"
```

Without `--legacy`, QA reads the workspace root. Stale packages (script hash
mismatch) are skipped unless `--all` is given; `--gate` exits with code `1`
when any FAIL finding exists.

## Render (Phase 3 foundations)

Plan a script into the deterministic 30 fps frame layout and render chunks
(no rendering yet — frame generation and the fast-compose/ffmpeg stages land
in later Phase 3 units):

```bash
./gradlew :cli:run --args="render plan <script.yaml> --slug <slug>"
./gradlew :cli:run --args="render plan <script.yaml> --slug <slug> --chunk-size 120 --json"
```

Beat boundaries are cumulative (`round(t_out * 30)`), the last beat absorbs
rounding, and chunk size must stay within 60–240 frames. Missing or
malformed scripts and out-of-range chunk sizes exit with code `5`.

Generate one preview source file per chunk (`chunk-<NNN>/Frames.kt` with the
embedded scene data):

```bash
./gradlew :cli:run --args="render frames <script.yaml> --slug <slug> --out-dir <dir>"
./gradlew :cli:run --args="render video <script.yaml> --slug <slug> --narration narration.wav --out-dir <package-dir>"
```

`render video` runs the full chain (plan → chunk sources → fast-compose →
assembly → ffmpeg encode → QA) writing `render.mp4` and
`render_report.json` into the package directory. QA failures exit with
code `1` after the report is written. A `render.lock` in the package
guards concurrent runs (removed when the run ends, success or
failure); `--resume` skips chunks whose generated sources and PNGs
are already complete. `--draft` renders at 720x1281 (density 3);
`--final` (the default) at 1080x1920 (density 4).

The 35 frame cards live in the isolated `:render:cards` Compose module
(`CardRegistry` id → `@Composable`, `SceneRenderer` resolving a frame
index to its cue, `CardPalette` mapping M3 theme roles). Generated
chunk sources import that render-package contract unchanged. Generated
scenes embed the account's dark palette roles, so cards render in the
account theme (unknown accounts fail `render frames`/`render video`
with code `5`). Cue stack cards draw as overlays above the main card,
in order; overlay cards skip their opaque background. Cards animate
as pure functions of cue-local time, and a cue's on-screen text can
carry fine parameters after `|params:` (e.g. `percent=42;delta=+3`,
`options=Delivery:38,Comida:27`).

Inspect a render package without touching it (derived state from the
chunk sources/PNGs, assembled index, MP4, and QA report on disk):

```bash
./gradlew :cli:run --args="render status <package-dir>"
./gradlew :cli:run --args="render status <package-dir> --json"
```

States: `empty` → `planned` → `rendering` → `assembled` → `encoded` →
`passed`/`failed` (by the report gate). Missing packages exit with
code `5`; a failed gate or malformed report exits with code `1`.

Build the legacy caption artifacts from a script's planned windows
(word-karaoke `captions.srt`/`captions.ass` plus per-beat
`subs-beats.srt`/`subs-beats.vtt`):

```bash
./gradlew :cli:run --args="captions build <script.yaml> --out-dir <dir>"
```

Build the statement cover and follow endcard posters for a script
(1080x1920 PNGs in the bundled account theme):

```bash
./gradlew :cli:run --args="covers build <script.yaml> --theme-account mentalidad_feroz --out-dir <dir>"
```

`covers build` writes `cover-stat.png` and `endcard-follow.png` into
the output directory. Missing or malformed scripts and unknown theme
accounts exit with code `5`. Rendering runs on the fast-compose
binary (like `render video`); a missing or failing binary exits with
code `4`.

Build the six posterkit template posters for a script
(`cover-statement`, `cover-question`, `stat-hero`, `quote-poster` at
1080x1080, `endcard-follow`, `endcard-list`) in the bundled account
theme:

```bash
./gradlew :cli:run --args="posters build <script.yaml> --theme-account mentalidad_feroz --out-dir <dir>"
```

`posters build` writes the six template PNGs into the output
directory. Missing or malformed scripts and unknown theme accounts
exit with code `5`; a missing or failing fast-compose binary exits
with code `4`.

Start the studio server (Ktor API on localhost; projects persist as
`projects/<id>.json` under the workspace root):

```bash
./gradlew :cli:run --args="serve --port 8080"
./gradlew :cli:run --args="serve --port 8080 --token <secret>"
./gradlew :cli:run --args="serve --port 8080 --public"
./gradlew :cli:run --args="serve --port 8080 --concurrency 2"
./gradlew :cli:run --args="serve --port 8080 --rate-limit-ip 900 --trust-proxy"
./gradlew :cli:run --args="serve --port 8080 --colab"  # enable colab renders
./gradlew :cli:run --args="serve --port 8080 --public --tunnel quick"
./gradlew :cli:run --args="studio serve --port 8080"
```

The API is rate limited per fixed 60-second window
(`--rate-limit-ip` 600/min per client IP, `--rate-limit-token`
1200/min per presented token, `--rate-limit-auth` 30/min of
failed-token attempts per IP): over-limit answers `429` with
`Retry-After` seconds. `GET /api/health`, the studio shell
(`/`, `/assets/*`, root bundle files) and i18n are always
exempt. Unknown non-API GET paths whose last segment has no
file extension serve the shell, so client routes survive
refresh; `/api/*` misses and file-like paths stay JSON 404.
Behind the Cloudflare tunnel without `--trust-proxy`
every client shares the loopback IP bucket, so the per-token
and failed-auth buckets carry the protection; enable
`--trust-proxy` only behind a proxy that overwrites
`X-Forwarded-For` (the future VPS mode; TLS terminates at the
proxy). With `--trust-proxy`, the client IP is the first
`X-Forwarded-For` entry when present and parseable, otherwise
the remote address. Raising the numbers is the tuning knob —
there is no off switch (0 is a configuration error).

`GET /api/health` reports status; `GET/POST /api/projects` and
`GET/PUT/DELETE /api/projects/{id}` manage studio projects. The
projects API requires the per-session token in the `X-Studio-Token`
header: pass `--token <secret>` or let `serve` generate one (printed
once at startup); `--public` binds all interfaces and always
resolves a token. With `--tunnel quick` (or `--tunnel named
--tunnel-name <name>`, credentials outside the repo) the studio
also launches `cloudflared`, prints the public URL with a warning
(the per-session token is still required and rotates every
session), records `jobs/tunnel.json`, and closes the tunnel on
exit; the server itself stays bound to loopback behind it.
Request bodies are capped (1 MiB JSON, 16 MiB
audio, 10 MiB account-bundle imports with per-entry/total zip
decompression limits; over-limit requests answer `413`), and the
server refuses to bind beyond loopback without a token.

The accounts API manages the workspace account store:
`GET/POST /api/accounts`, `GET/PUT/DELETE /api/accounts/{id}`,
`POST /api/accounts/{id}/validate`, `POST /api/accounts/import`
(raw zip body, `?force=true` to overwrite), and
`GET /api/accounts/{id}/export`. With zero accounts the list is
`[]`, and every account route requires the same `X-Studio-Token`
header. Bundles use the same zip format as `account export`:

```bash
curl -H 'X-Studio-Token: <token>' -o demo.zip \
  http://127.0.0.1:8080/api/accounts/demo/export
curl -X POST -H 'X-Studio-Token: <token>' \
  -H 'Content-Type: application/zip' --data-binary @demo.zip \
  'http://127.0.0.1:8080/api/accounts/import?force=true'
```

Serve the studio (the webApp is downloaded from the matching
GitHub Release and cached on first launch — see "Releases"):

```bash
./gradlew :cli:run --args="serve --port 8080"
./gradlew :cli:run --args="studio serve --port 8080"
```

`serve` (or `studio serve`) ensures the webApp bundle — a local
developer build wins, then the per-version cache, then the
verified Release download — and serves the shell at `GET /` with
its static assets under `GET /assets/*`; without any bundle, `/`
answers a JSON 404 and the API still works. Developers build the
bundle from source with `./gradlew :studio:web:build` (there is no
dedicated build command).

Web app (Compose Multiplatform, js + wasmJs): the `:webApp` module
builds the CMP browser client on the shared state/API client with
the native card preview. It is compile/link-proven in CI; the
served shell remains the Kotlin/JS distribution until the webApp
reaches parity and the release asset switches.

Multiplatform scope today: six product modules use the Kotlin
Multiplatform plugin (`:core:domain`, `:render:cards`,
`:studio:web`, `:shared`, `:webApp`, `:remote`), each with a subset
of the JVM, Android, JS and Wasm targets. The rest of the product
(`:core:engine`, `:core:accounts`, `:core:data`, `:studio:server`,
`:cli`, `:tui`, `:desktopApp`, `:androidApp`) is JVM/Android-only,
and there are no iOS or other native targets. This is the current
state of the build, not a roadmap commitment.

Android app (Compose): build/install with `./gradlew :androidApp:installDebug`
(needs Android SDK 37; CI installs it). Backend coordinates live in
app-private storage (URL in preferences, token encrypted with an
Android Keystore key and sent only as the `X-Studio-Token` header).
Debug builds additionally accept `api_url`/`token` intent extras
(the adb workflow) and fall back to the emulator host
`http://10.0.2.2:8080`; release builds ignore extras and, without
in-app configuration, show a configuration screen instead of
connecting anywhere. Release APKs are minified/shrunk (R8) and are
launch-smoke-tested on an emulator in CI
(`android-smoke.yml`).

Desktop app (Compose Desktop, native card preview):

```bash
./gradlew :desktopApp:run --args="--url=http://127.0.0.1:8080 --token=<token>"
```

It consumes the same studio API (projects/cues via `:shared`), with
backend URL/token from `--url`/`--token` args or the
`VIDEO_STUDIO_API_URL` / `VIDEO_STUDIO_TOKEN` env vars.

The shell loads the vendored legacy visual engines (`cuelib`,
`captionkit`, `posterkit`, `m3kit`, `guionstyles`) plus the 35
cuelib cards from `/assets/engines/manifest.json`, in dependency
order, and reports them in the Engines section. The engines remain
the browser's visual source; the Kotlin/JS shell reaches them
through interop (`window.CueLib`, `window.M3Kit`, …).

Export a publish package (captions + kit JSON + covers when a
rendered package exists) for a workspace script:

```bash
curl -X POST http://127.0.0.1:8080/api/export \
  -H 'X-Studio-Token: <token>' -H 'Content-Type: application/json' \
  -d '{"script":"scripts/demo.yaml"}' -o demo-publish-kit.zip
```

Render jobs run the Phase 3 pipeline behind the API:

```bash
# enqueue (script/narration paths are workspace-relative)
curl -X POST http://127.0.0.1:8080/api/render \
  -H 'X-Studio-Token: <token>' -H 'Content-Type: application/json' \
  -d '{"slug":"demo","script":"scripts/demo.yaml","narration":"audio/demo.wav"}'

# status, SSE progress, artifact download
curl -H 'X-Studio-Token: <token>' http://127.0.0.1:8080/api/jobs/<id>
curl -H 'X-Studio-Token: <token>' http://127.0.0.1:8080/api/jobs/<id>/events
curl -H 'X-Studio-Token: <token>' -o render.mp4 \
  http://127.0.0.1:8080/api/jobs/<id>/artifacts/render.mp4

# list jobs (newest first; optional ?status=queued|running|done|failed|cancelled&limit=1..500)
curl -H 'X-Studio-Token: <token>' 'http://127.0.0.1:8080/api/jobs?status=queued&limit=20'

# cancel a job (idempotent; answers the resulting job state)
curl -X POST -H 'X-Studio-Token: <token>' http://127.0.0.1:8080/api/jobs/<id>/cancel
```

`POST /api/render` answers `202` with the queued job and runs the
render in the background; when the waiting queue is full it
answers `503` with `Retry-After: 30` and persists nothing. Job
state persists under `jobs/<id>/job.json` and the render package
under `jobs/<id>/package/`. Request paths must stay inside the
workspace (root-relative or absolute) or the API answers `400`.
SSE emits `event: job` frames until `done`, `failed`, or
`cancelled`. Renders run through a bounded FIFO queue
(`--concurrency`, default 1; `--max-queued-jobs`, default 32,
bounds the *waiting* jobs only): extra jobs stay `queued` until
admitted; queued jobs resume after a server restart (even beyond
the cap), while a job that was `running` is marked `failed`
instead of resuming mid-render. Cancelling is cooperative: a
queued job never runs; a running job stops at its next progress
report or when its blocking render call returns — a runner stuck
in one long call that never reports progress keeps its slot
until it returns, with the state already reading `cancelled`.

Script analysis runs behind the same token and rate limits:
`POST /api/scripts/validate` (`{content, name?}`),
`POST /api/scripts/lint`, `POST /api/scripts/ab`,
`POST /api/scripts/adapt` and `POST /api/scripts/collision`
(`{scripts:[{name, content}], nuevo?, warningThreshold?, clashThreshold?}`)
take script YAML as content — never filesystem paths — and
answer the same reports as the CLI `--json` modes (`200` even
when checks fail; `400` only for malformed input, unknown
fields, empty or duplicate sets over the 200-entry cap, or
out-of-range thresholds; `413` over the 1 MiB body cap). They
write nothing: variant drafts, adapted scripts, collision
report files and captions lint stay CLI-only. `ab`/`adapt`
read bibles and accounts read-only from the server workspace
and exist only when one is configured.

Pipeline and radar stay read-only behind the same guard:
`POST /api/pipeline/plan` (`{stage}`, one of `pipeline`,
`pre-render`, `daily`, `weekly`, `all`) answers the dry-run
plan report with the store account count (`200` even with zero
accounts); `GET /api/pipeline/report` returns the last stored
execution report (`404` when absent, `500` when corrupt or
over 5 MiB). Pipeline execution itself runs as an async job since idea 50:
`POST /api/pipeline/run` (`{stages, strict, resume}`) answers
`202` with the queued job (`409` before enqueueing when no
accounts are configured, `503` when the waiting queue is
full) and progress/cancel follow the render jobs above —
cancel is cooperative between steps, a step blocked in a
network call is not interrupted mid-step, and the stored
report is written only when a run completes uncancelled.
`GET /api/radar/route` (`epThreshold`/`refThreshold`
query params, defaults from `IdeaRouter`) routes the latest
snapshot read-only — a missing snapshot rides the report's
FAIL findings with `200`. `GET /api/radar/metrics` answers
the metrics report over `fabrica-guiones/metricas/metricas.csv`
(`404` with the `--init` guidance when missing or empty), and
`GET /api/radar/topics` returns the newest dated snapshot
(`404` when none, `500` when the latest is corrupt — never an
older fallback). No endpoint writes files, synthesizes
metrics, or regenerates snapshots; briefs exist only in the
rendered markdown, so topics has no `--sin-briefs` equivalent.
Each finished package also carries a typed per-video recipe
(`recipe.json` beside its manifest, built by
`video-studio recipe build [<slug>|--all]`, shown with
`recipe show` and listed with `recipe list`): script beats,
hook text, voice and provenance with a schema version, where
absent data stays `null` and script/manifest conflicts are
reported rather than silently resolved (the build `--gate`
exits 1 on conflicts). The same store is read-only over the
API at `GET /api/recipes` and `GET /api/recipes/{slug}`
(`?account=` disambiguates a slug shared by several accounts).

Stored recipes close the script-metrics loop (`learn
evaluate`): metric rows — with optional `guardados` and
`seguidores` CSV columns, absent column meaning an absent
signal, never a zero — join to recipes by `(account, slug)`,
take views-weighted retention and per-1k-views rates, and are
judged by the workspace decision rules in
`fabrica-guiones/reglas-decision.json` (documented defaults
when absent; a malformed file is an error naming the field,
never a silent fallback). The report carries
`promote`/`keep`/`kill`/`insufficient-data` verdicts,
one-variable comparisons between same-account recipes
(`attributable` with deltas, or `confounded` listing every
differing dimension), and hook proposals written to
`fabrica-guiones/propuestas-hooks.json` for human review —
`GET /api/learn/report` serves the same computation
read-only, and every payload carries `"applied": false`:
nothing here publishes, schedules, or edits scripts.

The whole API surface is described by the generated OpenAPI
3.1 document at `GET /api/openapi.json` (token required):
built from route descriptors co-located with registration
plus the real DTOs' serialization descriptors, with a
conformance test that walks the actual routing tree in both
directions — no hand-maintained spec file, no Swagger UI,
nothing external.

`--draft` density/size
defaults mirror `render video`. Tunnel support and engine copies
land in later Phase 4 units.

Show a bundled per-account M3 theme pack (36 roles per scheme):

```bash
./gradlew :cli:run --args="render theme mentalidad_feroz"
./gradlew :cli:run --args="render theme mentalidad_feroz --dark --json"
```

Build the publish kit for a package (per-platform captions, schedules, and
`publish-kit.json`; the package is found by script SHA under `--salidas`):

```bash
./gradlew :cli:run --args="publish kit <script.yaml> --salidas <salidas-dir>"
./gradlew :cli:run --args="publish kit <script.yaml> --salidas <salidas-dir> --out-dir <dir> --json"
```

Caption copy comes only from the script and the account publication data.
Missing scripts/config exit with code `5`; missing packages and caption
limit violations exit with code `1`.

## Modules

| Module | Responsibility |
|---|---|
| `core/domain` | Serializable domain models and the `AccountStore` port |
| `core/accounts` | File-backed account store, deterministic zip export/import |
| `core/data` | Workspace detection and configuration |
| `core/engine` | Pipeline engine: scripts, audio, board/status, legacy parity tools, pipeline DAG |
| `render:cards` | Compose card scenes shared by MP4 frame rendering and previews |
| `studio:server` | Ktor studio backend: HTTP/SSE API, token auth, job queue, webApp delivery |
| `studio:web` | Kotlin/JS studio shell with the vendored legacy visual engines |
| `cli` | Clikt command-line application |
| `shared` | Multiplatform state, timeline logic and API client for the CMP clients |
| `desktopApp` | Desktop CMP client (JVM) |
| `androidApp` | Android CMP client |
| `webApp` | Web CMP client (JS + Wasm) |
| `remote` | Remote execution: Colab CLI transport, job runners, job records |
| `tui` | Isolated terminal UI (Mosaic dashboard, Mordant fallback) |
| `spike:cmp-render` | fast-compose feasibility spike (excluded from the default build; opt-in, see `spike/cmp-render/README.md`) |

## Language policy

Authored artifacts (code, comments, CLI output, docs, tests, commits) are in
English. Canonical YAML files use English keys (`voice`, `recipe`, `band`,
`publication`, `max_words`). Legacy Spanish data and its keys (`voz`, `receta`,
`banda`, `publicacion`, `max_palabras`) stay untouched in the read-only import
sources; the legacy importer maps them to the canonical English schema.

## Releases

Releases are cut manually from `main` via the **Release** workflow
(`workflow_dispatch`, `dry_run` on by default). It computes the next
SemVer from Conventional Commits since the last `v*` tag
(`scripts/next-version.sh`: `feat` minor, `fix`/`perf` patch, breaking
major — minor while still on `0.x`), builds with that version
embedded (`-PappVersion=<version>`), packs the webApp distribution
into `video-studio-webapp-<version>.zip`, the portable fat jar
(`video-studio-<version>-all.jar`, JDK 21+ on PATH to run), and
jpackage app images (`video-studio-<version>-linux-x64.tar.gz`,
`video-studio-<version>-windows-x64.zip`) and installers
(`video-studio-<version>-linux-x64.deb`,
`video-studio-<version>-linux-x64.rpm`,
`video-studio-<version>-windows-x64.msi`,
`video-studio-<version>-windows-x64.exe`) with `checksums.txt`, and
only when dry-run is off creates the annotated tag `v<version>` and
the GitHub Release (with generated notes and all assets attached).
The Windows job merges its sha256 lines into the published
`checksums.txt`.
After a release, bump the `appVersion` default in
`gradle.properties` to `<next-target>-SNAPSHOT` so local and CI builds
keep announcing the in-progress version rather than the shipped one.

Launching `serve` never compiles the webApp in production: a local
local developer build wins when present, then the per-version
cache (`~/.cache/video-studio/webapp/<version>/`), then a verified
download from the matching GitHub Release (the deterministic
`releases/download/v<version>/` URL for released CLIs; the latest
release for SNAPSHOT builds). The bundle is sha256-checked against
the release `checksums.txt` and extracted traversal-safely; offline
launches fall back to the cache. Without any bundle the API still
runs and `/` answers a JSON 404.

## Status

- Phases 0–3: scaffold, accounts, script/bible/board/status, audio
  subsystem, cards/posters/captions/publish-kit, real-binary render.
- Phase 4: Ktor studio backend (API, token auth, job queue, tunnel,
  vendored engines) and the Kotlin/JS shell.
- Phase 5: remote execution — Colab transport, job records, studio
  target routing.
- Phase 6: full legacy parity — all 47 PLAN §16.2 tools ported with
  tests, plus the executing pipeline DAG (`pipeline daily` and
  friends run the real stages in-process).
- Phase 7 (in progress): packaging (fat jar, app images and deb/rpm/
  msi/exe installers in every release since v0.3.0), Linux arm64 CI
  leg, docs and release hardening.

Migrating from the legacy Python farm? See [MIGRATION.md](MIGRATION.md).
The complete roadmap and acceptance criteria live in
[PLAN.md](PLAN.md); the generated operations manual is available via
`video-studio manual --write`.
