# PLAN — video-studio

> Rewrite of **Colab-Farm** as a Kotlin/JVM + Gradle KTS product, CLI/TUI-first,
> cross-platform (Linux amd64/arm64 and Windows amd64), with an optional web studio served
> by Ktor and frame rendering via `fast-compose`.
>
> **Status:** original specification (2026-12-08), kept as the historical
> record. Implementation has landed: Phases 0-6 complete, Phase 7 in
> progress (see §18 phase statuses and `odd/tasks/`). Where this document
> and the code disagree, the code and the phase-status notes win.
> **Repository:** `video-studio` (public, `main`).
> **Legacy payload:** `/root/dev/kotlin/colab-farm-todo-en-uno_2026-11-23` (76 MB, 555 files).
> **Implementation tracking:** `odd/tasks/<feature>.md` (versioned). This document is the
> specification, not the board.

---

## 1. Closed decisions

| Topic | Decision |
|---|---|
| Scope | **Full 1:1 parity** with the legacy, ordered in phases. Nothing is dropped silently. |
| Accounts | **N accounts, zero by default.** Accounts are data, not code. The CLI starts with no accounts; tests create fixtures. Accounts are added, edited, removed, validated, imported, and exported via CLI, TUI, and web. Canonical storage is one directory per account (`accounts/<id>/`) with `account.yml`, `bible.yml`, `series/*.yml`, and optional theme/assets. Legacy `cuentas.yml` is a read-only import source. |
| Web studio | **Kotlin/JS + kotlinx.html** for the shell, state, and persistence. The visual engines (`cuelib`, `captionkit`, `posterkit`, `m3kit`, `guionstyles`) are reused as versioned JS modules; they are the browser's visual contract. Ktor serves the studio and the API. **Recorded evolution (2026-12-08):** migrate the web/JS visual code to Compose Multiplatform clients (`androidApp`/`desktopApp`/`webApp` js+wasmJs over a shared module) using the `fast-compose` KMP library (`io.github.fast-compose:fast-compose`, Android/iOS/JVM/JS/Wasm) and the existing Compose cards in `render:cards`; the JS engines become web-only legacy until each engine reaches visual parity in CMP, then retire per engine. Spike first (one card, §18 CMP block). |
| Audio | **Pluggable subsystem** (ports/adapters): local `audio.cpp` (CLI or OpenAI-compatible server), configurable API providers, and the `z-ai` CLI as a legacy adapter for byte-for-byte parity. Curated role catalog on top of `model_specs` + `audiocpp_model_manager` + `--list-devices`. Cache keyed by `sha256(provider|model|voice|speed|seed|text)`. Fixed `--seed`. |
| Colab | **Both modes are interchangeable** (local and remote). `ExecutionTarget` + `ColabJobRunner` (`colab new/upload/exec/log/download/stop`, `colab run`, `--gpu/--tpu/--high-mem`). Ktor server + ephemeral Cloudflare tunnel. Continuous reporting with heartbeat and reconnection. Automatic artifact download on completion; logs on failure. `audiocpp_server` is never exposed directly: only Ktor with a token. |
| Terminal | **Clikt 5.2.1 + Mordant 3.1.1 + Mosaic 0.18.0** (`com.jakewharton.mosaic:mosaic-runtime`). Mosaic is isolated in the `tui` module, with a Mordant fallback. |
| Location | Repo at `/mnt/c/.../video-studio` so Windows Gradle can see it from PowerShell. Legacy payload outside the repo, at `~/dev`. `odd/` is versioned; `.atl/` is ignored. |
| Builds | Gradle/Kotlin live on Windows. Always invoke them with `powershell.exe -NoProfile -Command "Set-Location '<repo>'; .\gradlew.bat <task>"`. Never run `gradlew` from WSL. Never install JDK/Gradle/Kotlin in WSL. |

---

## 2. Sources of truth and evidence

| Source | What it provides |
|---|---|
| `LEEME.md` | Package overview, path map, 57/57 checks evidence, 22/22 reports, 07:30/09:30 AR cron. |
| `worklog.md` | Tasks 36–57 log, contracts, and historical decisions. |
| `fabrica-guiones/roadmap.md` | T1–T45 inventory and invariant principles. |
| `fabrica-guiones/cuentas.yml` | Legacy 3-account sample matrix (read-only import source): seeds, variants, voices, `receta`, `banda`. |
| `fabrica-guiones/biblias/*.yml` | Per-account style bible: voseo, `max_palabras`, `promedio_max`, vocab, CTA, `datos_con_numero`. |
| `fabrica-guiones/series/*.yml` | Per-account series; state derived from disk. |
| `fabrica-guiones/guiones/*.yaml` | 6 input scripts. |
| `fabrica-guiones/salidas/stat-rush-feroz/` | Real output package contract. |
| `fabrica-guiones/reportes/` | Report envelopes (JSON + MD) and thresholds. |
| `scripts/` | 47 Python scripts: 39 operational (manual) + 8 support/test. |
| `skills/colab-farm/` | `farm.js` (pure core), `export_package.mjs`, `render_package.py`, `voces.yml`, `manifest.json`, `demos/forja.html`. |
| `download/*.zip` | Authoritative skills (`cuelib`, `captionkit`, `posterkit`, `m3kit`, `guionstyles`, `colab-farm`). |
| `download/cuelib-studio.html` | Current web studio (792,264 B) to port. |
| `download/color-pack/` | Per-account M3 tokens (`tokens.json`, `theme.css`, `tokens.css`). |

**Rule:** when in doubt, the legacy payload wins. The PLAN describes intent; the actual files are the contract.

---

## 3. Invariants and non-negotiable rules

1. **Byte-for-byte determinism** for everything the legacy produces deterministically: scripts, reports, manifests, captions, packages, frames.
2. **Audio is the truth.** `SAMPLE_RATE = 24000`, `FPS = 30`, `SPF = 800` (800/24000 = 1/30 s). The hook lasts at most `HOOK_MAX_S = 3.0` (90 frames). Video duration is derived from `narration.wav`, not the other way around.
3. **Account data rules.** The account store + bibles define tone, vocabulary, CTA, and constraints. Accounts are data, not code: the product ships with zero accounts, and any number can be added, edited, removed, validated, imported, or exported. The code does not invent content or editorial decisions.
4. **State is derived from disk.** Series, board, tanda, and reports are computed by reading files; there is no hidden database or in-memory state that survives the process.
5. **Never invent content.** If a datum is missing, it is reported as missing; it is not filled with generic text.
6. **Gates use exit codes.** `--gate` returns `1` when a check fails and `0` when it passes. Reports are always written, even on failure.
7. **Comments: KDoc only.** Inline/trailing comments are forbidden. Mentioning `PLAN.md` in code is forbidden.
8. **Centralized versions.** Never hardcode versions. Use the catalog (`rootLibs.*`). If a library is missing, add it to the local `gradle/libs.versions.toml` and, once stable, propose it to the central catalog.
9. **Convention plugins** `io.github.alexanderrotela20.convention.*:1.1.8` and catalog `io.github.alexanderrotela20.catalog:version-catalog:1.2.7` where they apply. For pure JVM modules, use `kotlin("jvm")` + `application` with catalog versions.
10. **Never** use `com.android.library`/`com.android.application` in KMP, never `kotlin-android`, never `compose.*` accessors.
11. **Git:** branches `feat/`, `fix/`, `docs/`; Conventional Commits; PRs with `gh`. Do not commit without an explicit request.
12. **Language policy (non-negotiable).** All authored artifacts are written in **English**: `PLAN.md`, every `odd/` task document, code, KDoc, CLI output, reports, docs, tests, fixtures, commit messages, PR descriptions, and generated files. Existing legacy data files remain in their original Spanish because they are user content and must not be translated; their field names (for example `max_palabras`, `voz`, `receta`, `banda`) are preserved verbatim as data contracts. Canonical YAML files authored by the studio use English keys; the legacy importer maps the Spanish keys to the canonical English schema. The **only** bilingual surface is the studio web UI, which supports **English and Spanish**, detects the browser language (`navigator.language`), and persists the user's override. Chat replies to the user are in **Spanish**.
13. **No hardcoded accounts.** The CLI, TUI, and web studio must work with zero accounts. Commands that need an account require `--account <id>` or `--all-accounts`; tests create accounts in isolated temporary workspaces. No account list is compiled into the product.

---

## 4. Vision and goals

### 4.1 Vision

A single binary (`video-studio`) that replaces the Python/Node/Playwright farm with a Kotlin product:

- **CLI/TUI-first:** the entire pipeline works without a browser.
- **Reproducible:** same inputs → same outputs; gates and reports.
- **Cross-platform:** Linux amd64/arm64 and Windows amd64; no Python/Node dependency on the main path.
- **Extensible:** audio and render are ports with adapters; the studio is optional.
- **Remote:** the same pipeline runs locally or on Colab, with continuous reporting and automatic download.

### 4.2 Measurable goals

- 47/47 legacy scripts with a Kotlin equivalent and a parity test.
- 35/35 `cuelib` cards rendered by `fast-compose` (or a documented and approved fallback).
- 6/6 `guionstyles` styles with validation and cue planning.
- Any number of accounts (zero by default) with audio, theme, covers, posters, and publishing assets; account CRUD and import/export work from CLI, TUI, and web.
- Studio functional parity verified by the legacy 186-check suite.
- Remote Colab job with heartbeat, reconnection, download, and failure reporting.
- `doctor` green on Linux amd64, Linux arm64, and Windows amd64.

### 4.3 Non-goals (in this rewrite)

- Changing the legacy editorial model or business rules.
- Introducing an LLM script generator (the legacy is rule-based; `z-ai` is used for TTS/ASR/search).
- Replacing the studio's visual engines with Compose Web.
- Automatically publishing to TikTok/Reels/Shorts (the legacy generates kits; publishing is human).

---

## 5. High-level architecture

```
┌──────────────────────────────────────────────────────────────────────┐
│                         video-studio (CLI/TUI)                       │
│  Clikt commands  ·  Mordant output  ·  Mosaic dashboard (tui module) │
└───────────────┬───────────────────────────────┬──────────────────────┘
                │                               │
     ┌──────────▼──────────┐         ┌──────────▼──────────┐
     │      core/          │         │      audio/         │
     │ domain · data ·     │         │ api · catalog ·     │
     │ engine · analysis   │         │ providers · qa      │
     └──────┬───────┬──────┘         └──────────┬──────────┘
            │       │                           │
   ┌────────▼──┐ ┌──▼──────────┐      ┌─────────▼─────────┐
   │ render/   │ │  studio/    │      │  remote/          │
   │ cards ·   │ │  web (JS) · │      │ targets · jobs ·  │
   │ frames ·  │ │  server     │      │ colab · monitor   │
   │ ffmpeg    │ │  (Ktor)     │      │                   │
   └────────┬──┘ └──┬──────────┘      └─────────┬─────────┘
            │       │                           │
     ┌──────▼───────▼───────────────────────────▼─────────┐
     │  filesystem: fabrica-guiones/ · salidas/ · reportes/ │
     │  cache/ · jobs/ · renders/ · frames/ · previews/     │
     └──────────────────────────────────────────────────────┘
```

**Main flow:**

```
accounts/<id>/ (account + bible + series) + script
        │
        ▼
  pre-render (validation, collision, vault, pacing)
        │
        ▼
  audio (per-beat TTS, ASR/alignment, QA)
        │
        ▼
  render (Compose frames → fast-compose → ffmpeg)
        │
        ▼
  package (captions, posters, covers, publish, manifest)
        │
        ├── local
        └── Colab (remote job + download)
```

---

## 6. Repository structure

```
video-studio/
├── settings.gradle.kts
├── build.gradle.kts
├── gradle.properties
├── gradle/
│   ├── libs.versions.toml          # local catalog (only what the central one lacks)
│   └── wrapper/
├── build-logic/                    # only if a custom packaging plugin is needed
├── accounts/                       # canonical per-account store (empty by default)
│   └── .gitkeep
├── core/
│   ├── domain/                     # models, value objects, errors, ports
│   ├── accounts/                   # account store, validation, import/export, legacy migration
│   ├── data/                       # YAML/JSON, repositories, file layout, reports
│   └── engine/                     # pipeline, gates, derived state, status
├── audio/
│   ├── api/                        # TtsPort, AsrPort, AlignmentPort, VoicePort
│   ├── catalog/                    # ModelSpec, RoleBinding, HardwareProbe, DevicePlan
│   ├── provider-audiocpp/          # CLI + OpenAI-compatible server
│   ├── provider-openai/            # configurable compatible provider
│   ├── provider-zai/               # legacy adapter
│   ├── provider-mock/              # deterministic tests
│   └── qa/                         # WAV analysis, silence, clipping, duration
├── render/
│   ├── api/                        # RenderPort, FramePlan, RenderResult
│   ├── theme/                      # m3kit ported to Kotlin (tokens)
│   ├── cards/                      # 35 Compose cards + registry
│   ├── captions/                   # captionkit port (word-level)
│   ├── posters/                    # posterkit port (covers/posters)
│   ├── frames/                     # frame plan, chunks, Kotlin generator, fast-compose runner
│   ├── ffmpeg/                     # encode, mixdown, mux, QA
│   └── manager/                    # resumable, lock, report
├── studio/
│   ├── web/                        # Kotlin/JS + kotlinx.html; reused JS engines
│   │   ├── src/jsMain/kotlin/
│   │   ├── src/jsMain/resources/   # copied legacy engines/cards
│   │   └── src/jsTest/
│   └── server/                     # Ktor: static, API, SSE, auth, tunnel
├── remote/
│   ├── api/                        # ExecutionTarget, JobSpec, JobRunner, JobEvent
│   ├── local/                      # LocalJobRunner
│   ├── colab/                      # ColabCli, ColabJobRunner, bootstrap, artifacts
│   └── monitor/                    # heartbeat, reconnection, report
├── cli/                            # Clikt: commands, global options, exit codes
├── tui/                            # isolated Mosaic; Mordant fallback
├── odd/
│   └── tasks/                      # feature documents (versioned)
├── docs/                           # manual, architecture, migration, command reference
├── fixtures/
│   └── legacy/                     # minimal input + expected output subset for golden tests
│       └── accounts/               # test-only account fixtures (legacy 3 are samples, not defaults)
├── .github/workflows/
├── .gitignore
├── LICENSE
├── README.md
└── PLAN.md
```

**Module rule:** `core/domain` depends on nobody. `core/data` depends on `domain`. `core/accounts` depends on `domain` and `data`. `core/engine` depends on all three. `audio`, `render`, and `remote` depend on `core`. `studio/server` depends on `core`, `audio`, `render`, and `remote`. `cli` depends on everything. `tui` depends on `cli`/`core` only through interfaces.

---

## 7. Stack and dependencies

### 7.1 Base

| Component | Version / source |
|---|---|
| Kotlin | 2.4.0 (catalog) |
| Gradle | 9.6.1 (wrapper) |
| JDK | 17+ to compile; 21 to run/CI (jpackage) |
| Koin | 4.2.2 (catalog) |
| kotlinx.serialization | catalog |
| kotlinx.coroutines | catalog |
| kotlinx.datetime | catalog (if present; otherwise `java.time`) |
| Ktor | 3.x (verify latest stable; add to the local catalog) |
| Clikt | 5.2.1 |
| Mordant | 3.1.1 |
| Mosaic | 0.18.0 (`com.jakewharton.mosaic:mosaic-runtime`) |
| kotlinx.html | 0.12.0 (catalog) |
| ksoup | 0.2.x (verify; add to the local catalog) |
| kaml | 0.6x/0.7x (verify; add to the local catalog) |
| JUnit5 + kotlin.test | catalog / standard |
| Shadow (fat jar) | `com.gradleup.shadow` (verify version; add if missing) |
| PDF | `openhtmltopdf` + PDFBox (decision subject to a spike; see §23) |
| Playwright (studio e2e only) | Node in CI; not a production runtime |

### 7.2 Catalog rules

- `rootLibs.*` for everything already in `io.github.alexanderrotela20.catalog:version-catalog:1.2.7`.
- `gradle/libs.versions.toml` local only for what is missing (Clikt, Mordant, Mosaic, Ktor, ksoup, kaml, PDF, Shadow, Playwright).
- Never declare versions in `build.gradle.kts`.
- Pure JVM modules use `kotlin("jvm")`; Compose render modules use the Compose plugin **only** in `render/`, isolated from the rest.

### 7.3 Compose and `fast-compose`

`fast-compose` 0.3.0 uses Compose 1.12.2. The `render/cards` module must compile against a compatible version and, preferably, render **from source** so `fast-compose` uses its embedded runtime. Passing a jar compiled against another version risks binary incompatibility. **Mandatory spike in Phase 3** before porting the 35 cards.

---

## 8. Domain model

### 8.1 Main types

| Type | Fields |
|---|---|
| `Account` | `id`, `label`, `seed`, `variant`, `personality?`, `voiceId`, `recipe`, `band`, `publication?`, `status` (`active`/`paused`/`archived`), `theme?`, `assets?` |
| `AccountBundle` | `account`, `bible`, `series[]`, `theme?`, `assets[]`, `manifest` |
| `AccountValidation` | `valid`, `errors[]`, `warnings[]` |
| `AccountStore` (port) | `list`, `get`, `create`, `update`, `delete`, `validate`, `exportBundle`, `importBundle`, `importLegacy` |
| `StyleBible` | `account`, `name`, `tone`, `treatment`, `maxWords`, `averageMax`, `preferredVocab`, `avoidedVocab`, `forbiddenPhrases`, `ctaPatterns`, `numbersRequireData`, `requireNumberSource`, `notes` |
| `Series` | `account`, `id`, `name`, `premise`, `episodes[]` |
| `Episode` | `id`, `title`, `status` (derived), `angle?`, `scriptPath?`, `packagePath?`, `suggestedStyle?` |
| `Script` | `style`, `account`, `duration`, `voiceWpm`, `topic`, `beats[]` |
| `Beat` | `id`, `role`, `tIn`, `tOut`, `onScreen`, `stack`, `onText`, `voice`, `brollCue?` |
| `Cue` | `id`, `cardId`, `params`, `window`, `text`, `layer` |
| `VoiceProfile` | `id`, `label`, `provider`, `model`, `voiceRef`, `referenceText`, `voiceId`, `speed`, `wpmEst`, `language`, `seed`, `sampleRate` |
| `Package` | `slug`, `manifest`, `audio`, `captions`, `posters`, `covers`, `stage`, `render`, `publish` |
| `Manifest` | `tool`, `version`, `script{file, sha256, style, account, topic, plannedDurationS}`, `voice{voiceId, zaiVoice, speed, wpmEst, synth}`, `audio{perBeat{wav, sha256, durationS, frames}}` |
| `Report` | `tool`, `version`, `generatedAt`, `gate`, `items[]`, `summary`, `data` |
| `Job` | `id`, `target`, `spec`, `state`, `events[]`, `artifacts[]` |
| `JobEvent` | `ts`, `type`, `phase`, `progress`, `message`, `data?` |
| `ModelSpec` | `id`, `family`, `tasks[]`, `languages[]`, `variants[]`, `precision`, `sizeBytes`, `minRamGb`, `minVramGb`, `backends[]`, `license`, `commercialUse`, `voiceClone`, `streaming`, `defaultPackage`, `sourceUrl`, `sha256?` |
| `RoleBinding` | `role`, `candidates[]`, `constraints`, `default` |
| `HardwareProfile` | `os`, `arch`, `cpuCores`, `ramGb`, `devices[]` |
| `DevicePlan` | `backend`, `deviceId`, `threads`, `reason` |
| `ProviderConfig` | `id`, `kind`, `baseUrl`, `model`, `voice`, `tokenEnv`, `timeoutMs`, `retries`, `concurrency`, `priority` |

### 8.2 Errors

- `DomainError` (sealed): `ValidationError`, `NotFound`, `Conflict`, `GateFailure`, `ProviderError`, `RenderError`, `RemoteError`, `ConfigError`.
- Each error carries `code`, `message`, `hint?`, `cause?`. Commands translate them to exit codes (§10.3).
- Provider errors are classified as `transient` (retry) or `permanent` (do not retry).

---

## 9. Data formats

### 9.1 Account store

Canonical layout: one directory per account.

```
accounts/<id>/
├── account.yml       # id, label, seed, variant, voice, recipe, band, publication, status
├── bible.yml         # style bible for this account
├── series/*.yml      # series and episodes for this account
├── theme/            # optional M3 tokens / color pack
└── assets/           # optional fonts, images, voice references
```

- `accounts/` is empty by default; the repo ships with `.gitkeep` only. The CLI starts with zero accounts.
- Account ids are slugs (`^[a-z0-9][a-z0-9_-]{1,62}[a-z0-9]$`), unique, immutable after creation; underscores are preserved for legacy parity.
- `account.yml` canonical fields: `id`, `label`, `seed`, `variant`, `personality?`, `voice`, `recipe` (`name`, `theme`, `retiming`, `stacking`), `band` (`style`, `gain_db`, `duck_db`, `sfx_db`, `sfx`), `publication?`, `status`.
- Canonical `bible.yml` fields: `account`, `name`, `tone`, `treatment`, `max_words`, `average_max`, `preferred_vocab`, `avoided_vocab`, `forbidden_phrases`, `cta_patterns`, `numbers_require_data`, `require_number_source`, `extra_rules`, `notes`.
- Canonical `series/*.yml` fields: `account`, `id`, `name`, `premise`, `episodes[]` (`id`, `title`, `angle?`, `status`, `script_path`, `package_path`, `suggested_style?`).
- Legacy import maps the Spanish keys (`voz`, `personalidad`, `receta`, `banda`, `publicacion`, `max_palabras`, `promedio_max`, `vocab_preferido`, `vocab_evitado`, `frases_prohibidas`, `cta_patrones`, `datos_con_numero`, `exigir_origen_numeros`, `cuenta`, `nombre`, `premisa`, `episodios`, `angulo`, `guion_slug`, `estilo_sugerido`) to the canonical English schema.
- Legacy import: `account import --legacy <payload>` reads `cuentas.yml`, `biblias/*.yml`, and `series/*.yml`, maps each account to `accounts/<id>/`, and validates the result. It never overwrites an existing id without `--force`.
- Export/import: `account export <id> --out <file.zip>` produces a deterministic bundle (`account.yml`, `bible.yml`, `series/`, `theme/`, `assets/`, `manifest.json`); `account import <file.zip>` validates and writes it. `account export --all --out <file.zip>` bundles every account; `account import --all <file.zip>` imports them.
- `cuentas.yml` is a **read-only legacy import source**, not the canonical store. A compatibility export (`account export --format legacy`) regenerates `cuentas.yml` + `biblias/` + `series/` for the legacy tools.
- `init` creates the workspace with zero accounts; `init --legacy <path>` imports the legacy 3 sample accounts.
- **CLI behavior.** `account add <id>` accepts `--label`, `--seed`, `--voice`, `--recipe`, `--band`, and `--from <bundle|dir>`; missing required values are prompted interactively. It creates `accounts/<id>/` with `account.yml`, a minimal `bible.yml`, and an empty `series/`. `account edit <id>` updates only the provided fields. `account clone <id> --new-id <new-id>` copies a bundle. `account validate <id> [--gate]` returns `AccountValidation` and exits `1` on `--gate` failure.

### 9.2 Legacy `biblias/*.yml` (import source)

`cuenta`, `voz` (voseo), `max_palabras`, `promedio_max`, `vocab_preferido`, `vocab_evitado`, `frases_prohibidas`, `cta_patrones`, `datos_con_numero`, `exigir_origen_numeros`, `notas`.

### 9.3 Legacy `series/*.yml` (import source)

`cuenta`, `id`, `nombre`, `premisa`, `episodios[]` (`id`, `titulo`, `estado` derived). State is computed from `salidas/` and `guiones/`; it is not persisted as truth.

### 9.4 `guiones/*.yaml`

`estilo`, `cuenta`, `duracion`, `voz_wpm`, `tema`, `beats[]` (`id`, `rol`, `t_in`, `t_out`, `on_screen`, `stack`, `on_text`, `voz`, `broll_cue?`).

### 9.5 `voces.yml`

Legacy: `id`, `zai_voice`, `speed`, `wpm_est`, `label?`. New optional: `provider`, `model`, `voice_ref`, `reference_text`, `voice_id`, `seed`, `sample_rate`, `language`. Legacy ids are preserved (`em_alex`, `tongtong`, etc.).

### 9.6 `manifest.json`

Must reproduce the real contract of `salidas/stat-rush-feroz/manifest.json`:
`tool`, `version`, `guion{file, sha256, estilo, cuenta, tema, estiloDuracionPlanificadaS}`,
`voz{vozId, zaiVoice, speed, wpmEst, synth}`, `audio{perBeat{wav, sha256, duracionS, frames}}`.
Additional package fields (`render`, `publish`) are documented against the real file before implementation.

### 9.7 `reportes/*.json` + `*.md`

Envelope: `tool`, `version`, `generatedAt`, `gate`, `items[]`, `summary`, `data`. `items` carry `id`, `status` (`ok`, `warn`, `fail`, `skip`), `message`, `evidence?`. MD files are the readable view; JSON is the source.

### 9.8 `catalog/models.yml` (new)

```yaml
version: 1
roles:
  tts.es.narrative:
    candidates: [audiocpp:kokoro-es, openai:gpt-4o-mini-tts, zai:tongtong]
    constraints: {language: es, commercial: true}
    default: audiocpp:kokoro-es
providers:
  - id: audiocpp
    kind: audiocpp-cli
    binary: audiocpp_cli
    priority: 10
  - id: openai
    kind: openai-compatible
    base_url: ${OPENAI_BASE_URL}
    token_env: OPENAI_API_KEY
    priority: 20
  - id: zai
    kind: zai-cli
    binary: z-ai
    priority: 30
```

`catalog/audio-cpp.snapshot.json` is generated from `model_specs/*.json` + `audiocpp_model_manager list --json`; it is never edited by hand.

### 9.9 Serialization rules

- JSON: `kotlinx.serialization`, `prettyPrint` only in reports; stable ordering; `encodeDefaults = false` unless the contract requires defaults.
- YAML: `kaml`, with `explicitNulls = false` and preserved key order; round-trip tested against legacy files.
- Dates: ISO-8601 with offset; in deterministic artifacts, `generatedAt` is omitted or fixed by parameter (`--now`), never a hidden `Instant.now()`.
- LF line endings; UTF-8 without BOM; lowercase hex sha256.
- No absolute paths in versioned artifacts; paths relative to the repo.

---

## 10. CLI

### 10.1 Command tree

```
video-studio
├── init [--legacy <path>] [--force]
├── doctor [--json] [--gate]
├── config get/set/list
├── inspect [path]
├── version
├── account list/show/add/edit/remove/validate/clone
├── account export <id|--all> --out <file.zip> [--format native|legacy]
├── account import <file.zip|--legacy <path>> [--force]
├── voice list/show/test
├── bible lint [--account] [--gate]
├── series plan/status
├── script new/list/validate/adapt/ab
├── radar metrics/topics/route
├── verify claims/sources/handles
├── vault list/add
├── broll plan
├── pacing check
├── identity check
├── render plan/frames/video/status [--slug] [--density] [--chunk] [--resume]
├── captions build [--slug]
├── covers build [--slug]
├── posters build [--slug]
├── audio tts/asr/align/doctor/models/install/bench
├── package build [--slug] [--synth] [--render] [--all]
├── publish kit [--slug]
├── calendar build [--since]
├── campaign plan
├── retention import/analyze
├── qa audio [--gate]
├── optimize [--gate]
├── dub plan/build
├── snapshot create/list/restore/purge
├── mediakit build
├── bio build
├── linkbio build
├── playbook build
├── manual build
├── usage report
├── board [--gate]
├── pipeline pre-render/daily/weekly [--silent] [--strict] [--resume]
├── job list/show/logs/cancel
├── remote colab new/run/exec/upload/download/stop/status/usage
├── serve [--port] [--public] [--tunnel quick|named] [--token]
├── studio serve
├── tui
└── skills check/restore
```

### 10.2 Global options

`--cwd <path>`, `--config <path>`, `--account <id>`, `--all-accounts`, `--json`, `--quiet`, `--verbose`, `--no-color`, `--seed <n>`, `--target local|colab`, `--profile <name>`, `--timeout <s>`.

`--account` scopes commands that operate on a single account; `--all-accounts` iterates every account. With zero accounts, commands that require one fail with exit code `5` and a hint to `account add` or `account import`.

### 10.3 Exit codes

| Code | Meaning |
|---|---|
| 0 | Success |
| 1 | Gate failure (`--gate`) |
| 2 | Invalid usage / arguments |
| 3 | Provider/network error (audio, search) |
| 4 | Render error (fast-compose, ffmpeg) |
| 5 | Configuration error (invalid YAML/JSON, missing file) |
| 6 | Remote error (Colab, tunnel) |
| 130 | Interrupted (Ctrl-C) |

### 10.4 Output

- Human: Mordant (colors, tables, spinners) unless `--json`/`--quiet`.
- `--json`: one JSON object per command on stdout; logs to stderr.
- Progress: `--verbose` shows phases; `--quiet` shows only errors.
- Never mix logs with JSON on stdout.

---

## 11. TUI

- `tui` module isolated; Mosaic 0.18.0.
- Main screen: pipeline state, active jobs, render progress, audio usage, gate alerts.
- Actions: start `pipeline daily`, view `board`, open `job`, cancel, open the studio in the browser.
- Account management: list, create, edit, remove, validate, import, export; uses the same `AccountStore` services as the CLI. With zero accounts, the account screen shows an empty state with create/import actions.
- Fallback: if Mosaic fails to compile or the terminal does not support it, `--no-tui` uses Mordant with the same information.
- No duplicated logic: the TUI consumes the same services as the CLI.
- Foundation landed (Phase 6 pull-forward): isolated `:tui` module with `TuiSnapshotService` (accounts via the shared `AccountStore`, board via `BoardBuilder`, tanda via `TandaStatusChecker`, hardware via `HardwareProbe`, jobs via a tolerant `jobs/<id>/job.json` reader), the declared §11 action catalog with enablement, a Mosaic main screen (`runMosaicMain` over the shared lines) and the identical Mordant plain fallback. CLI: `video-studio tui [--no-tui] [--json] [--legacy <payload>]` (exit 5 on a missing payload directory). Action execution and account-management screens are follow-up units on the same snapshot. Action execution landed next: `RemoteJobRecord(s)` moved to `:remote` (one shared persistence for CLI/studio/TUI) and `TuiActionExecutor` runs the catalog headlessly behind `tui --action <id> [--job <id>]` (`pipeline-daily` is the planner dry-run, matching `pipeline daily` today; `open-studio` reports the serve command pending serve-lifecycle wiring).

---

## 12. Audio subsystem

### 12.1 Ports

```kotlin
interface TtsPort { suspend fun synthesize(req: TtsRequest): TtsResult }
interface AsrPort { suspend fun transcribe(req: AsrRequest): AsrResult }
interface AlignmentPort { suspend fun align(req: AlignRequest): AlignResult }
interface VoicePort { suspend fun list(): List<VoiceProfile>; suspend fun test(id: String): VoiceTestResult }
```

### 12.2 Catalog and hardware

- `ModelCatalog`: loads `catalog/models.yml` + `audio-cpp.snapshot.json`; validates roles and constraints.
- `HardwareProbe`: `audiocpp_cli --list-devices --json`; `OperatingSystemMXBean` for RAM/CPU; optional `nvidia-smi`; OS/arch.
- `DevicePlanner`: chooses backend (`cpu`, `cuda`, `vulkan`, `metal`, `best`) and device; respects `minRamGb`/`minVramGb`; explains the decision in `DevicePlan.reason`.
- `ModelInstaller`: `audiocpp_model_manager install <id>`; verifies sha256; caches in `models/`.

### 12.3 Providers

| Provider | Kind | Use |
|---|---|---|
| `AudioCppCliProvider` | `audiocpp-cli` | Local TTS/ASR/clone/VC; `--task`, `--family`, `--model`, `--backend`, `--device`, `--seed`, `--threads`. |
| `AudioCppServerProvider` | `audiocpp-server` | OpenAI-compatible HTTP: `/v1/audio/speech`, `/v1/audio/transcriptions`, `/v1/models`, `/v1/tasks/run`. |
| `OpenAiCompatibleProvider` | `openai-compatible` | Any compatible endpoint (OpenAI, LocalAI, etc.); configurable base URL/model/voice. |
| `ZaiCliProvider` | `zai-cli` | `z-ai tts`/`z-ai asr`; byte-for-byte legacy parity. |
| `MockProvider` | `mock` | Deterministic sine wave for tests. |

### 12.4 Resolution and fallback

1. Explicit `VoiceProfile.provider`, if present.
2. `RoleBinding` by role (language, license, hardware).
3. `candidates` chain; tried in order.
4. Fallback only on `transient` errors; `permanent` errors are reported.
5. Per-attempt timeout; bounded backoff retries; per-provider semaphore.
6. The result always includes `provider`, `model`, `seed`, `sha256`, `durationS`, `metrics`.

### 12.5 Cache and determinism

- Key: `sha256(provider|model|voice|speed|seed|text|format|sampleRate)`.
- Location: `cache/audio/<prefix>/<key>.wav` + `<key>.json` (metadata).
- Hit: reused without calling the provider; sha256 verified.
- Fixed `--seed` by default (0 or the voice's seed); document that some GPU models may be non-deterministic; for parity, use CPU or the cache.
- Internal format: WAV PCM 16-bit, 24 kHz, mono (the legacy uses 24 kHz); explicit conversion if the provider returns another format.
- `narration.wav` is composed of per-beat WAVs with planned durations; the video is fitted to the audio.

### 12.6 Audio QA

- `qa audio`: duration, silence, clipping, DC offset, sample rate, channels, sha256.
- Comparison with the plan (`farm.js`): frames per beat, hook <= 3 s.
- `--gate` fails on: duration outside tolerance, clipping, excessive leading/trailing silence, wrong sample rate.

### 12.7 Procedural synthesis (idea 38, delivered)

- Seeded pure-Kotlin PCM beds beside TTS (`core/engine/.../audio/procedural/`): PolyBLEP square/saw, sine/triangle oscillators, ADSR, FM pair, Karplus-Strong pluck, one-pole filtered noise; mulberry32-seeded sequencer with exact sample-boundary onsets; presets `pulse`/`arp`/`pad` plus `sfx-sweep`/`sfx-blip`/`sfx-noise` one-shots as data. CLI `audio procedural` writes stereo 48 kHz WAV (exact frames, fades, -1 dBFS ceiling, 300 s cap, `--json` report with sha256). Same seed + params = byte-identical WAV. Not wired into the render pipeline yet — mixing into video is a later decision. See `docs/procedural-audio.md`.

---

## 13. Render

### 13.1 Pipeline

```
FramePlan → ChunkPlanner → FramesGenerator (Kotlin) → fast-compose → PNGs
   → FrameAssembler → FfmpegEncoder → RenderQa → render_report.json
```

### 13.2 FramePlan

- `totalFrames = round(durationS * 30)`.
- `framesPerBeat = round(beatDurationS * 30)`; the last beat absorbs rounding.
- `hookFrames <= 90`.
- Each frame has `index`, `t = index / 30.0`, `beatId`, `cueStates[]`.
- The plan is deterministic and serialized to `frames/plan.json`.

### 13.3 ChunkPlanner

- Default size: 120 frames (range 60–240).
- Memory budget: measured peak RSS ~1.0 GB for the whole render process tree at `--density 4` (Phase 2 baseline, run 51930504787 — the earlier ~5 GB/chunk figure was never measured and is withdrawn); do not parallelize chunks on the same machine by default until Phase 4 budgets bytes in flight.
- Output: `frames/chunk-000/`, `chunk-001/`, ...
- Resumable: only under the complete Phase 1 resume key (§13.8b) — chunk metadata (`resume.json`) must match on `Frames.kt` hash, density/size, card sources, binary and fonts, and every recorded PNG must revalidate by sha256 and dimensions.

### 13.4 FramesGenerator

Generates one Kotlin file per chunk with:

- `@PreviewParameterProvider<Int>` yielding the chunk's frame indices.
- `@Preview(widthDp = 270, heightDp = 480, showBackground = true)` + `@PreviewParameter`.
- A `Scene` embedded as Kotlin data (cues, theme, account, assets) to avoid I/O at render time.
- Import of `CardRegistry` and `SceneRenderer`.

**Golden rule:** cards are pure functions of `t`. `rememberInfiniteTransition`, `withFrameNanos`, `System.currentTimeMillis()`, and real-clock animations are forbidden. Everything is computed from `t` and the parameters.

### 13.5 FastComposeRunner

- Locates the binary: `FAST_COMPOSE_BIN`, `fast-compose` on PATH, or `tools/fast-compose/bin/fast-compose`.
- Command: `fast-compose render <Frames.kt> -o <out> --density 4 --size 270x480 --wait 0 --no-progress --json`.
- Validates: exit 0, parseable JSON, PNG count == chunk frames, dimensions 1080×1920.
- Configurable timeout; bounded retry on transient failure; log to `frames/chunk-XXX/fast-compose.log`.
- If a card fails: report `cardId`, frame, and error; do not silence it.

### 13.6 FrameAssembler

- Renames to a continuous `%05d.png`.
- Verifies count and per-frame sha256; writes `frames/index.json`.
- Detects duplicate or missing frames; fails with diagnostics.

### 13.7 FfmpegEncoder

```
ffmpeg -y -framerate 30 -i frames/%05d.png -i narration.wav \
  -c:v libx264 -preset medium -crf 18 -pix_fmt yuv420p -g 60 \
  -c:a aac -b:a 192k -ar 48000 -movflags +faststart \
  render.mp4
```

- `-g 60` (2 s GOP) as in the legacy.
- `yuv420p` is mandatory for compatibility.
- No `-shortest` (strict-engine Phase 1): duration mismatches are explicit pre-render/QA errors, never silent truncation.
- 48 kHz AAC audio; the internal WAV is 24 kHz and is resampled at mux time.
- `--dry-run` prints the command without executing it.

### 13.8 RenderQa

- `ffprobe -v error -print_format json -show_format -show_streams render.mp4`.
- Verifies: duration ≈ `narration.wav`, 30 fps, 1080×1920, `yuv420p`, AAC audio stream, full decode (`ffmpeg -v error -i render.mp4 -f null -`).
- Writes `render_report.json` with `tool`, `version`, `slug`, `frames`, `durationS`, `fps`, `resolution`, `videoCodec`, `audioCodec`, `sha256`, `gate`, `items[]`, plus the versioned Phase 1 `instrumentation` block (per-stage and per-chunk wall times with fast-compose attempts, binary identities, PNG bytes, cache hits/misses, narration-vs-planned durations).

### 13.8b Strict resume and pre-render validation (Phase 1)

- Resume key per chunk (`frames/chunk-NNN/resume.json`): `Frames.kt` hash + density/size geometry + card-source hash + fast-compose binary hash + declared font identity. Reuse also revalidates every recorded PNG by sha256 and IHDR dimensions; truncated/corrupt PNGs re-render. Draft PNGs never satisfy a final resume; card/font/binary changes invalidate at identical dimensions. Chunk directories are cleaned before re-rendering.
- Before any rendering: temporal coverage must hold, and the narration WAV duration must match the planned duration within 0.2 s — mismatches fail loud with nothing written.
- `render.lock` is atomic (`createFile`) with `pid` + start epoch; a dead-pid or over-24h lock is recovered with a reported warning, a live one aborts untouched.

### 13.8c Content cache (Phase 3)

- Shared action cache + CAS under `<workspace>/cache/renders/` (CLI/server wiring; deletable entire — a miss only costs a re-render). Chunk key = sha256 of canonical IR for the range (frames in range + adjacent prev/next cue descriptors, exactly what the renderer consults) + theme hash + card-source hash + fast-compose binary hash + declared font identity + resolution + rational fps + pixel format + seed + engine/preset-ABI versions + encoder label (`png` for PNG chunks). Every factor changing changes the key.
- Blobs are individual PNGs content-addressed by sha256 (`blobs/<hh>/<sha>`); chunk manifests reference them, so identical PNGs are stored once and an already-valid chunk is never rewritten (early cutoff). Writes are temp+rename; reads verify size, sha256 and IHDR dimensions — corruption evicts and misses.
- Quota (default 2 GiB) with LRU eviction by manifest mtime, pinning for in-flight chunks, and GC from live manifests (unpinned non-live chunks and orphan blobs are collected). Editing one beat re-renders only chunks whose IR changed (its own chunk plus boundary neighbours whose crossfade context changed); the final assembled hash after an edit must equal a clean render's.

### 13.8d Scheduler (Phase 4)

- Chunks run in parallel on separate pools (render = fast-compose processes, cache I/O = resumable/CAS materialization; encode stays a later phase on the calling thread). In-flight work is bounded by bytes, not task count: a chunk reserves `frames × w×h×4 × 2` (chunk + assembled copies) before starting; reservations release only when the chunk is assembled in order, so the reorder window toward the encoder is budget-bounded and the earliest pending chunk stays critical-path first. A single chunk always progresses even if its reservation exceeds the budget.
- Adaptive splitting (opt-in, disabled by default): a chunk slower than the threshold can split the next unstarted large chunk into halves (own dirs/keys, assembled by global frame index). It defaults off because Phase 2 measured that pixel hashes differ across chunk partitions — splitting changes boundary pixels versus the sequential partition, so enabling it is a deliberate quality-visible choice, not a free speedup. Transient render failures retry within a per-job attempt budget (`FastComposeRunner` attempts).
- Real cancellation: `RenderVideoService.requestCancel()` / seam polling stops scheduling and interrupts in-flight renders (`ProcessCommandRunner` destroys the child process on interrupt); studio jobs map it to `JobCancelledException` via the spec's `jobId`. Parallelism 1 (default in tests) keeps the exact sequential Phase 1–3 path.

### 13.9 Cards (35)

| Category | Cards |
|---|---|
| `bg` (5) | `bg/quiet-stage`, `bg/liquid-waves`, `bg/parallax-motes`, `bg/generative-pattern`, `bg/metaballs` |
| `camera` (1) | `camera/slow-push` |
| `data` (8) | `data/bar-rise`, `data/counter-roll`, `data/progress-ring`, `data/slider-stat`, `data/sparkline-metric`, `data/stat-card`, `data/step-line`, `data/unit-grid` |
| `emphasis` (4) | `emphasis/hand-circle`, `emphasis/highlight-sweep`, `emphasis/spotlight-dim`, `emphasis/strike-swap` |
| `host` (4) | `host/corner-bubble`, `host/follow-cta`, `host/lower-third`, `host/side-panel` |
| `narrative` (7) | `narrative/chat-play`, `narrative/definition-card`, `narrative/duel-split`, `narrative/list-pop`, `narrative/myth-switch`, `narrative/poll-chips`, `narrative/quiz-chips` |
| `text` (6) | `text/banner-tip`, `text/impact-open`, `text/keyword-pop`, `text/quote-card`, `text/typewriter`, `text/word-rise` |
| `transition` (4) | `transition/black-slam`, `transition/color-slam`, `transition/shape-wipe`, `transition/theme-flip` |

Each card has a `CardSpec` (id, category, parameters, text slots, minimum/maximum duration) and a pure `@Composable`. `CardRegistry` maps id → composable and validates parameters.

### 13.10 Captions and posters

- `render/captions`: `captionkit` port (word-level karaoke, 5 presets). Generates `captions.ass`, `captions.srt`, `subs-beats.srt`, `subs-beats.vtt`.
- `render/posters`: `posterkit` port (covers/posters 1080×1920 and 1080×1080). Rendered with the same `fast-compose` (dedicated previews) or a static renderer if the card requires it.
- `render/theme`: `m3kit` port (72 roles, `mcu`); per-account tokens from `color-pack/tokens.json`.

### 13.11 Performance

- Measured baseline (strict-engine Phase 2, `bench/render-baseline.json`): GitHub Actions run 51930504787 (2026-12-26, https://github.com/rotalexdev/video-studio/actions/runs/51930504787) on AMD EPYC 9V74 / 16 GB / Temurin 21.0.13.1, fast-compose sha256 `d03f60a1…01b4b`, ffmpeg 8.0.1. Medians at density 4: W5 (150f, chunk 120) 50.7 s ≈ 3.0 fps; W15 (450f) 143.7 s @120 / 135.8 s @240 / 157.9 s @60 ≈ 2.9–3.3 fps; W45 (1350f, chunk 120) 428.7 s ≈ 3.2 fps (RTF ≈ 9.5). Peak process-tree RSS ≈1.0 GB in every configuration; disk ≈140–155 KB/frame (write amplification ≈52–63× the MP4). The previously recorded claims (120 frames = 109 s, 4.9 GB RSS, ~5 GB/chunk, 1030 frames ≈ 16–18 min) were never measured and are withdrawn: on this fingerprint 120 frames take ≈40 s and 1030 frames ≈5.5 min. Correctness hashes are deterministic per fixture+chunk-size but differ across chunk sizes (pixel-level chunk invariance does not hold; source-level does) — one hash per configuration is recorded in the baseline.
- Parallelism measured (Phase 4, run 52235364108, W15/chunk 120, Intel Xeon Platinum 8573C runner, swap 3.2 GB present): p1 median 143.1 s / 1.01 GB peak RSS; p2 97.5 s (**1.47×**, efficiency 0.73, 1.76 GB); p4 97.1 s (**1.47×**, efficiency 0.37, 1.80 GB) — identical correctness hash `dae123b63048…` at every level (the Phase 2 baseline hash). With adaptive splitting force-enabled (run 52224701718) p4 reached 73.8 s median but the hash changed (`efb6a1e40cf6…`): splitting trades boundary pixels for speed, so it stays opt-in (§13.8d). Beyond p2 the serial encode/assembly tail dominates; RSS grows roughly linearly per concurrent fast-compose process (~0.8 GB each).
- Optimize later (Phases 5–7: measured encode path, audio clock/ABI/conformance, cost budget; `--density 3` for draft).
- Modes: `--draft` (720×1280, density 3), `--final` (1080×1920, density 4).
- Do not use `./gradlew clean` to force freshness; use `fast-compose` with `--force` only if freshness fails and document it.

---

## 14. Web studio

### 14.1 Architecture

- `studio/web`: Kotlin/JS (browser target), `kotlinx.html`, `kotlinx.serialization`, `kotlinx.coroutines`.
- `studio/server`: Ktor; serves static assets, API, SSE, auth, and tunnel.
- Reused JS engines: `cuelib`, `captionkit`, `posterkit`, `m3kit`, `guionstyles` (copied to `src/jsMain/resources/engines/`). They are the visual source for the current web shell; they are not rewritten in Kotlin/JS in this phase. **CMP migration recorded 2026-12-08:** the target architecture moves every client to Compose Multiplatform (shared state/API client + `androidApp`/`desktopApp`/`webApp`); previews render natively from the Compose cards (`render:cards`, already the MP4 frame source via the fast-compose binary) and the `fast-compose` KMP library (`FastComposePreview` over generated scene sources) where runtime rendering is needed, on JVM/JS/Wasm alike. JS engines stay web-only legacy until per-engine visual parity is green in CMP; the Kotlin/JS shell remains the parity baseline until then.
- The Kotlin/JS shell builds the DOM with `kotlinx.html` and calls the engines through interop.

### 14.2 State

`StudioState`: `project`, `cues`, `selectedId`, `playhead`, `zoom`, `theme`, `recipe`, `audio`, `undoStack`, `redoStack`, `dirty`, `jobId`.
Persistence: `projects/<id>.json` on disk; debounced autosave; undo/redo history in memory + snapshot.

### 14.3 Features (legacy studio parity)

- Timeline with drag, resize, snap, and keyboard.
- Add/delete/duplicate cues; change card and parameters.
- Live preview with `CUELIB.renderCard`.
- Live captions with `CaptionKit`.
- Posters/covers with `PosterKit`.
- Per-account theme with `M3Kit`.
- Account management: list, create, edit, remove, validate, import, export; zero-account empty state with create/import actions.
- Recipes (`recipe.theme`, `retiming`, `stacking`) and soundtrack band.
- Audio playback and scrub.
- Export project, render MP4, download package.
- Undo/redo, shortcuts, zoom, dark/light mode.

### 14.4 Internationalization

- The studio UI is **bilingual: English and Spanish only**.
- On first load, detect `navigator.language` (and `navigator.languages`): `es*` → Spanish; everything else → English. Fallback: English.
- The user can switch language in the UI; the choice is persisted in `localStorage` and takes precedence over detection.
- UI strings live in `i18n/en.json` and `i18n/es.json`; no hardcoded UI copy in components.
- All other artifacts (CLI, reports, docs, tests, code, `PLAN.md`, `odd/` tasks) are English-only.

### 14.5 Ktor API

| Method | Route | Use |
|---|---|---|
| GET | `/` | Studio shell |
| GET | `/assets/*` | Static assets (JS, CSS, fonts) |
| GET | `/api/health` | Status |
| GET | `/api/projects` | List |
| GET | `/api/projects/{id}` | Project |
| PUT | `/api/projects/{id}` | Save |
| POST | `/api/projects` | Create |
| POST | `/api/render` | Enqueue render (`503` + `Retry-After: 30` when the waiting queue is full) |
| GET | `/api/jobs` | List jobs (newest first; `status`/`limit` filters) |
| POST | `/api/jobs/{id}/cancel` | Cancel job (idempotent; `cancelled` is terminal) |
| GET | `/api/jobs/{id}` | Status |
| GET | `/api/jobs/{id}/events` | Progress SSE |
| GET | `/api/jobs/{id}/artifacts/{name}` | Download |
| POST | `/api/audio/tts` | TTS |
| POST | `/api/audio/asr` | ASR |
| GET | `/api/audio/models` | Catalog |
| POST | `/api/export` | Export package |
| GET | `/api/theme/{account}` | Tokens |
| GET | `/api/accounts` | List accounts |
| POST | `/api/accounts` | Create account |
| GET | `/api/accounts/{id}` | Account bundle |
| PUT | `/api/accounts/{id}` | Update account |
| DELETE | `/api/accounts/{id}` | Remove account |
| POST | `/api/accounts/{id}/validate` | Validate account |
| POST | `/api/accounts/import` | Import bundle |
| GET | `/api/accounts/{id}/export` | Export bundle |
| POST | `/api/scripts/validate` | Validate script content (report as data) |
| POST | `/api/scripts/lint` | Word/bible lint over named script contents |
| POST | `/api/scripts/ab` | A/B hook variants (workspace read-only) |
| POST | `/api/scripts/adapt` | Cross-account feasibility matrix (read-only) |
| POST | `/api/scripts/collision` | Pairwise topic collisions (no report files) |
| POST | `/api/pipeline/plan` | Pipeline dry-run plan (`stage` selection) |
| POST | `/api/pipeline/run` | Enqueue pipeline execution job (`503` when the waiting queue is full, `409` with zero accounts) |
| GET | `/api/openapi.json` | Generated OpenAPI 3.1 spec (conformance-tested against the routing tree) |
| GET | `/api/recipes` | List stored per-video recipes (sorted by account, slug) |
| GET | `/api/recipes/{slug}` | One stored recipe (`?account=` disambiguates shared slugs) |
| GET | `/api/learn/report` | Script-metrics learn report (verdicts, one-variable comparisons, hook proposals; always `"applied": false`) |
| GET | `/api/pipeline/report` | Last stored pipeline execution report |
| GET | `/api/radar/route` | Route latest radar ideas (`epThreshold`/`refThreshold`) |
| GET | `/api/radar/metrics` | Metrics radar over `metricas.csv` |
| GET | `/api/radar/topics` | Latest dated radar topics snapshot |

### 14.6 Auth and tunnel

- Per-session token: `--token` or generated; printed once; compared in constant time.
- Rate limiting (fixed 60s windows): per-IP `--rate-limit-ip` (600/min), per-token `--rate-limit-token` (1200/min, keyed by SHA-256 of the presented token), failed-auth `--rate-limit-auth` (30/min per IP; exhausted budget answers `429` instead of `401`, valid tokens never blocked by it). Over-limit: `429` + `Retry-After`. Exempt: health, shell, static assets, i18n. Client IP is the connection remote address unless `--trust-proxy` (first `X-Forwarded-For` entry if present and parseable, else the remote address; later entries are never scanned); behind the tunnel without proxy trust the per-IP bucket is a shared loopback bucket. There is no off switch; 0 is a configuration error.
- Default bind `127.0.0.1`; `--public` enables the tunnel and requires the token.
- Jobs: the waiting queue is bounded (`--max-queued-jobs`, default 32; over-cap submits get `503` and persist nothing, and a server restart re-enqueues persisted queued jobs even over the cap). Cancelling is cooperative: a queued job never runs; a running job stops at its next progress report or when its blocking render call returns — a runner stuck in one long call that never reports progress keeps its slot until it returns, with state already reading `cancelled`.
- Scripts API (idea 47, delivered): content-in only (no client paths), stateless (writes nothing), gate-as-data (200 with the CLI `--json` report shapes); malformed input, unknown fields, empty/duplicate sets (cap 200) and out-of-range thresholds answer `400` naming the field. `ab`/`adapt` resolve bibles, accounts and the vault manual read-only from the server workspace via `ScriptWorkspaceContext`, register only with a workspace root, and reject non-id account values with `400`. Variant/draft writes, collision report files and captions lint stay CLI-only.
- Pipeline/radar API (idea 48, delivered): read-only only — the pipeline plan (`POST /api/pipeline/plan`, `pipeline` maps to `[pre-render, daily]`, zero accounts still answers 200 with `accounts: 0`) and the last stored report (`GET /api/pipeline/report`, 404 when absent, 500 when corrupt or over 5 MiB), plus radar route/metrics/topics over the workspace (missing metrics or snapshot answers 404 with the CLI guidance; a missing route snapshot rides the report's own FAIL findings with 200). Pipeline execution is exposed as an async job since idea 50 (below); no read endpoint writes files, synthesizes metrics, or regenerates snapshots. Briefs exist only in the rendered markdown, so topics has no `--sin-briefs` equivalent.
- Pipeline execution (idea 50, delivered): `POST /api/pipeline/run` enqueues a typed pipeline job on the same bounded queue/cancel/SSE/recovery machinery as renders (`202` with the job, `409` before enqueue with zero accounts, `503` queue full). Progress advances per step (`stage/tool` message) and cancel is cooperative between steps — a step blocked in a network call is not interrupted mid-step, exactly like render cancel. The stored `pipeline.json` report is written only when a run completes uncancelled, so a cancel never overwrites the previous report; a completed run with FAILED steps still ends the job `done` with the failure count in its message.
- Video recipe (idea 51, delivered): `VideoRecipe` (`schemaVersion` 1) is built post-render from the typed script plus the parsed legacy manifest — script wins on conflict, every conflict is reported, absent data stays `null` — and stored atomically as `recipe.json` beside `manifest.json` under `salidas/<folder>/`, joined everywhere by `(account, slug)`. CLI: `recipe build [<slug>|--all]` (`--gate` exits 1 on conflicts), `recipe show`, `recipe list`. API: `GET /api/recipes` and `GET /api/recipes/{slug}` (`409` when a slug exists under several accounts and none is given, `404` when unknown, `500` on a corrupt stored recipe). Music fields have no source in today's manifests and stay `null`.
- Script-metrics learn loop (idea 52, delivered): `metricas.csv` gains optional `guardados`/`seguidores` columns (absent column = `null` signal end-to-end; legacy CSVs parse byte-identically). `LearnLoop` joins rows to recipes by `(account, slug)` only when the slug is unambiguous, computes views-weighted retention and per-1k-views sends/saves/followers (no views = unavailable, never zero-invented), and applies the versioned `fabrica-guiones/reglas-decision.json` rules (in-code defaults when absent; malformed = typed error naming the field, never a silent fallback). Verdicts are `promote`/`keep`/`kill`/`insufficient-data` (below `minViews`/`minSamples` is always insufficient-data). Same-account pairs differing in one non-null dimension (hook, dominant preset, voice, music, duration bucket) are `attributable` with signal deltas; anything else is `confounded` listing the differing dimensions. CLI `learn evaluate` writes `fabrica-guiones/propuestas-hooks.json` (`--gate` exits 1 with no proposals); `GET /api/learn/report` computes the same report read-only. Every payload carries `"applied": false`: nothing publishes, schedules, or edits scripts or bibles.
- Cloudflare quick tunnel: `cloudflared tunnel --url http://127.0.0.1:<port> --no-autoupdate`; parses `https://*.trycloudflare.com`; prints it and stores it in `jobs/<id>/tunnel.json`.
- Named tunnel: `--tunnel-name` + credentials outside the repo.
- The tunnel closes on exit; the token rotates per session.
- `audiocpp_server` is never exposed: the studio calls Ktor, and Ktor calls the local provider.

### 14.7 Studio tests

- Playwright against the production build.
- Port the legacy 186 checks (interactions, states, export).
- Visual snapshots with tolerance; compare against the legacy on fixtures.
- Auth test: no token → 401; invalid token → 401; valid token → 200.
- Tunnel test with a `cloudflared` stub (no real network in CI).
- i18n test: `navigator.language = es-AR` → Spanish; `en-US` → English; persisted override wins.

---

## 15. Remote execution / Colab

### 15.1 Model

```kotlin
sealed interface ExecutionTarget { data object Local : ExecutionTarget; data class Colab(val config: ColabConfig) : ExecutionTarget }
interface JobRunner { suspend fun submit(spec: JobSpec): JobId; fun monitor(id: JobId): Flow<JobEvent>; suspend fun download(id: JobId, dest: Path); suspend fun cancel(id: JobId) }
```

`JobSpec`: `id`, `target`, `command` (CLI args), `inputs` (files/dirs), `outputs` (globs), `env`, `timeout`, `heartbeatInterval`, `artifactBundle`.

### 15.2 ColabJobRunner

1. `colab new -s <name> [--gpu <type>] [--tpu <type>] [--high-mem]` or `colab run`.
2. Create bundle: `job.json`, `run.sh`, `bootstrap.sh`, inputs, fat jar, `fast-compose` linux-x64 (or download with sha256), audio references.
3. `colab upload -s <name> bundle.zip /content/bundle.zip`.
4. `colab exec -s <name> -f bootstrap.sh` (or `colab ssh`).
5. Monitor: heartbeat `/content/job/heartbeat.json` + log `/content/job/job.log`; poll every 5 s; if no heartbeat for 2 intervals → `stale`; reconnect.
6. Success: `colab download` of `out.zip`; verify sha256; extract to `jobs/<id>/`.
7. Failure: download `diagnostics.zip` (logs, `nvidia-smi`, `df`, env); report.
8. `colab stop -s <name>` unless `--keep`.

### 15.3 Server on Colab

- `video-studio serve --public --tunnel quick` in the session.
- Prints URL and token; the local client can open it.
- The server uses the same API; the tunnel is only transport.
- If the session dies, the monitor marks `failed` and downloads logs when possible.

### 15.4 Security and limits

- Do not upload secrets; tokens via env; `.gitignore` for OAuth.
- The quick tunnel is public but unguessable; token mandatory; warn.
- Colab quotas and limits: report `usage`; do not assume a GPU; fall back to local CPU.
- Idempotency: `job.id` + `bundle.sha256`; if the job is complete, do not repeat; if it is running, attach.
- Bounded retries; never retry a permanent failure (for example, exhausted quota).

### 15.5 Tests

- `colab` stub (script) simulating `new/upload/exec/download/stop` and writing heartbeats.
- Job state machine: `queued → uploading → running → downloading → done|failed|cancelled`.
- Reconnection and lost-heartbeat tests.
- Manual test with a real session (not in CI).

---

## 16. Pipeline and the 47-tool map

### 16.1 Operational order

- **PRE-RENDER:** `filtro_palabras` (T13), `biblia_estilo` (T14), `anticolision` (T15), `boveda` (T21), `series_plan` (T16), `pacing` (T39).
- **DAILY:** `calendario` (T23), `qa_audio` (T28), `retencion` (T27), `doctor` (T34), `render_gestor` (T29b), `tablero` (T22), `tanda_status`.
- **WEEKLY:** `radar_temas` (T11), `verifica_datos` (T12), `enrutador` (T33), `optimizador` (T35), `dub_planner` (T36), `fatiga_formato` (T43).

`pipeline` orchestrates the DAG; each tool writes its report; `--strict` stops at the first failure; `--resume` skips completed steps; `--silent` for cron.

With zero accounts, `pipeline` exits with a configuration error and a hint to `account add` or `account import`; `board` shows an empty state. `--account <id>` scopes a run; `--all-accounts` iterates every account.

### 16.2 Parity table

| Legacy script | T | Responsibility | Kotlin target | Phase | Parity notes |
|---|---:|---|---|---|---|
| `ab_hooks.py` | T26 | A/B hook variants from the vault | `core/engine/ab` + `cli script ab` | 6 | Same deterministic selection. |
| `adaptador.py` | T32 | Adapt a script to another account/voice | `core/engine/adapt` + `cli script adapt` | 6 | Bible rules; no LLM. |
| `anticolision.py` | T15 | Script collision (Jaccard) | `core/analysis/collision` + `cli script collision` | 1 | Thresholds 0.42/0.55; `{pares[]}` envelope. |
| `armar_zip.py` | — | Package skills | `cli package bundle` | 6 | Utility. |
| `biblia_estilo.py` | T14 | Bible/style lint | `core/analysis/bible` + `cli bible lint` | 1 | `max_palabras`, vocab, CTA. |
| `boveda.py` | T21 | Validated material vault | `core/vault` + `cli vault` | 6 | State on disk. |
| `broll_banco.py` | T19 | Deterministic b-roll bank | `core/broll` + `cli broll` | 6 | No non-deterministic downloads. |
| `calendario.py` | T23 | Editorial calendar | `core/calendar` + `cli calendar` | 6 | N accounts, cadence. |
| `campanas.py` | T42 | Weekly campaigns | `core/campaign` + `cli campaign` | 6 | Weekly plan. |
| `check_zips.py` | — | Verify skill zips | `cli skills check` | 6 | Utility. |
| `covers.py` | T31 | Covers | `render/posters` + `cli covers` | 3 | 1080×1920. |
| `doctor.py` | T34 | Diagnostics D1–D8 | `core/doctor` + `cli doctor` | 0/6 | Cross-reference. |
| `dub_build.py` | T10 | Build dubbing | `core/dub` + `cli dub build` | 6 | Audio + ASR. |
| `dub_planner.py` | T36 | Dubbing plan | `core/dub` + `cli dub plan` | 6 | Languages/voices. |
| `enrutador.py` | T33 | Route ideas to account/series | `core/router` + `cli radar route` | 6 | Jaccard. |
| `explora_estructuras.py` | — | Inspect structure | `cli inspect` | 0 | Utility. |
| `fatiga_formato.py` | T43 | Format fatigue F1–F3 | `core/analysis/fatigue` + `cli format fatigue` | 6 | Windows. |
| `filtro_palabras.py` | T13 | 71-term/8-category word filter | `core/analysis/words` + `cli script lint` | 1 | Exact list. |
| `fuentes_vivas.py` | T40 | Live sources | `core/verify/sources` + `cli verify sources` | 6 | Ktor + ksoup. |
| `handles.py` | T41 | Verify handles | `core/verify/handles` + `cli verify handles` | 6 | HTTP + cache. |
| `identidad.py` | T17 | Visual identity | `core/identity` + `cli identity` | 6 | Checks. |
| `link_bio.py` | T25 | Link-in-bio | `studio/web/bio` + `cli bio` | 4/6 | HTML. |
| `manual_op.py` | T44 | Operations manual | `docs/manual` + `cli manual` | 6 | From command metadata. |
| `matriz_lib.py` | — | Shared library | `core/data` + `core/domain` | 1 | Paths, YAML, slug, normalization. |
| `mediakit.py` | T38 | Media kit PDF | `core/mediakit` + `cli mediakit` | 6 | Deterministic PDF. |
| `optimizador.py` | T35 | Correlation optimization | `core/optimize` + `cli optimize` | 6 | Metrics CSV. |
| `pacing.py` | T39 | Pacing/rhythm | `core/analysis/pacing` + `cli pacing` | 6 | wpm, pauses. |
| `pipeline.py` | — | Orchestrator | `cli/pipeline` | 1/6 | DAG, `--strict`, `--resume`. |
| `playbook.py` | T24 | Playbook | `core/playbook` + `cli playbook` | 6 | Markdown. |
| `publish_kit.py` | T8 | Publishing kit | `core/publish` + `cli publish kit` | 3/6 | Captions, hashtags, schedule. |
| `qa_audio.py` | T28 | Audio QA | `audio/qa` + `cli qa audio` | 2/6 | WAV, silence, clipping. |
| `radar.py` | T9 | Radar metrics | `core/radar/metrics` + `cli radar metrics` | 6 | CSV. |
| `radar_temas.py` | T11 | Topic radar | `core/radar/topics` + `cli radar topics` | 6 | Search (`z-ai`/API). |
| `render_gestor.py` | T29b | Render manager | `render/manager` + `cli render status` | 3 | Resumable, lock. |
| `restore_skills.py` | — | Restore skills | `cli skills restore` | 6 | Utility. |
| `retencion.py` | T27 | Retention | `core/retention` + `cli retention` | 6 | Curves, hooks. |
| `series_plan.py` | T16 | Series plan | `core/series` + `cli series` | 1/6 | Derived state. |
| `smoke_t16_t19.py` | — | Smoke T16–T19 | tests | 6 | Port to JUnit. |
| `smoke_t21_t25.py` | — | Smoke T21–T25 | tests | 6 | Port to JUnit. |
| `smoke_t26_t45.py` | — | Smoke T26–T45 | tests | 6 | Port to JUnit. |
| `snapshot.py` | T37 | Snapshots | `core/snapshot` + `cli snapshot` | 6 | Deterministic zip. |
| `srt_beats.py` | T30 | Per-beat subtitles | `render/captions` + `cli captions` | 3 | ASS/SRT/VTT. |
| `tablero.py` | T22 | 9-block board | `core/board` + `cli board` | 1/6 | `--gate`. |
| `tanda_status.py` | — | Tanda status | `core/engine/status` + `cli status` | 1 | Summary. |
| `uso.py` | T45 | Usage/costs | `core/usage` + `cli usage` | 6 | `usage.json`. |
| `verifica_datos.py` | T12 | Verify claims | `core/verify/claims` + `cli verify claims` | 6 | Sources. |
| `voz_huella.py` | T18 | Voice fingerprint | `audio/voiceprint` + `cli voice test` | 2/6 | TTS + ASR. |

**Total:** 47 scripts = 39 operational (manual) + 8 support/test. Every one has a target and a phase.

---

## 17. Skills and cards

### 17.1 Skills

| Skill | What it provides | Target |
|---|---|---|
| `cuelib` | 35 cards, engine (ease/text/sketch), studio | `render/cards` (Compose port) + `studio/web` (reused JS) |
| `captionkit` | Word-level karaoke, 5 presets | `render/captions` (Compose) + `studio/web` (JS) |
| `posterkit` | Covers/posters | `render/posters` (Compose) + `studio/web` (JS) |
| `m3kit` | 72 roles, `mcu` | `render/theme` (Kotlin tokens) + `studio/web` (JS) |
| `guionstyles` | 6 styles, validate/planCues | `core/script` (Kotlin) + `studio/web` (JS for preview) |
| `colab-farm` | `farm.js`, `export_package.mjs`, `render_package.py` | `core/package` + `render/frames` + `audio` + `remote` |

### 17.2 Styles

`story-turn`, `myth-tear`, `stat-rush`, `method-steps`, `concept-drop`, `objection-chat`.

Each style defines beats by fraction/energy, validations, and cue planning. The Kotlin port must reproduce `validate` and `planCues` with the same thresholds.

### 17.3 `farm.js` (contract)

- `FPS = 30`, `SPF = 800`, `SAMPLE_RATE = 24000`, `HOOK_MAX_S = 3.0`.
- `replan`, `captionLines`, `posterSpecs`, `narrationPlan`, `buildManifest`.
- The Kotlin port is the source of truth for the frame/audio plan; it is tested against the JS with fixtures.

### 17.4 `export_package.mjs` (12 steps)

script → cached TTS (`sha256(voice|speed|text)`) → ffprobe → replan → gates → cues → captions → `narration.wav` → posters → `stage.html` → `manifest.json`. The Kotlin port reproduces the order and the gates.

### 17.5 `render_package.py`

Playwright PNG 1080×1920 → ffmpeg H.264 yuv420p 30fps GOP 60 + AAC 48k; resumable; ffprobe/decode/audio/sha256 QA. It is replaced by `fast-compose` + `FfmpegEncoder`; the gates and report are preserved.

---

## 18. Phases

### Phase 0 — Bootstrap

**Delivery:** multi-module Gradle repo, local catalog, minimal CI, `doctor`, `version`, `config`, `inspect`, `PLAN.md`, `README.md`, `LICENSE`, `.gitignore`.

**Acceptance:**
- `.\gradlew.bat build` on Windows and `./gradlew build` on Linux.
- `video-studio version` and `video-studio doctor --json` work.
- Linux/Windows CI is green.
- `account list --json` returns `[]`; `doctor` warns that no accounts are configured.
- No Python/Node dependency on the main path.

### Phase 1 — Core + read-only CLI

**Delivery:** domain, account store, data, YAML/JSON, account CRUD/validate/import/export, legacy import, bibles, series, `script validate`, `board`, `status`, `pipeline --dry-run`, `doctor` D1–D8.

**Acceptance:**
- `script validate` on the 6 scripts matches the legacy.
- `board --json` matches (normalized) `reportes/tablero.json`.
- `doctor` reproduces D1–D8.
- Golden tests with legacy fixtures.
- Account CRUD works with zero default accounts; `account export`/`import` round-trips; legacy import creates the 3 sample accounts; duplicate id and invalid voice are rejected.
- `pipeline` with zero accounts fails with a clear configuration error and a hint.

### Phase 2 — Audio

**Delivery:** ports, catalog, hardware, providers (mock, z-ai, audio.cpp CLI/server, OpenAI-compatible), cache, voice profiles, `audio doctor/models/tts/asr`, `qa audio`.

**Acceptance:**
- `z-ai` produces the same WAV (sha256) as the legacy on a fixture.
- `audio.cpp` CPU generates a valid WAV in a spike (small model).
- Cache hit/miss correct.
- `qa audio --gate` fails on clipping/silence/wrong sample rate.

### Phase 3 — Render

**Delivery:** theme, 35 Compose cards, captions, posters, frame plan, chunks, `fast-compose` runner, ffmpeg, QA, `render frames/video`, `covers`, `posters`, `captions`, `publish kit`.

**Acceptance:**
- 1 card renders with `fast-compose` (spike).
- 35/35 cards render (or an approved, documented fallback).
- A 300-frame 1080×1920 scene produces an MP4 with correct duration/fps/audio.
- Determinism: two runs → same frame hashes (or documented SSIM ≥ 0.999).
- Performance within budget (120 frames ≤ 2 min).

### Phase 4 — Studio

**Delivery:** Kotlin/JS + kotlinx.html, JS engines, Ktor, auth, tunnel, account management UI, `serve`.

**Acceptance:**
- Parity with the legacy 186 checks.
- End-to-end export from the studio.
- Token auth (401/200) and tunnel with a stub.
- `audiocpp_server` not exposed.
- Bilingual UI (EN/ES) with browser detection and persisted override.
- Web account CRUD/import/export and zero-account empty state.
- Bounded local job queue: in-process FIFO worker pool with configurable concurrency (default 1); `queued` jobs are re-enqueued after a restart, `running` jobs from a dead session are marked `failed`.
- API hardening P1 lands **before** the tunnel unit: request-body size limits, zip import entry/size limits (no zip bombs), and fail-closed startup when binding beyond loopback without a token.

#### Deferred decisions recorded (2026-12-08)

Recorded during Phase 4 for later implementation; they do not block the current units unless noted.

- **Queues and parallelism.** Current `JobService` launches renders unbounded on `Dispatchers.Default`. Decided: **Option A — bounded in-process worker pool** (FIFO channel + N coroutines, `--concurrency` on `serve`, default 1 because one render already saturates CPU via ffmpeg/fast-compose). Rejected: a bare semaphore (no FIFO order or queue visibility) and external brokers such as Redis/RabbitMQ/Kafka (ops burden, breaks the single-binary/no-install rule). **Option D — separate worker processes claiming jobs from the `jobs/` directory** — is deferred until CLI and studio must share one queue; the on-disk job layout already supports it. Local queueing is distinct from remote execution (§15 `JobRunner`/Colab).
- **CMP migration (web/JS → Compose Multiplatform).** Verified against the `fast-compose` GitHub org on 2026-12-08: one Maven artifact `io.github.fast-compose:fast-compose` (latest `0.3.0`, the same version the render binary pins) publishes Android/iOS/JVM/JS/Wasm variants, with `rememberComposeCode(source)` + `FastComposePreview(code)` rendering Compose source at runtime including foundation/Material3/icons/resources bindings. Decided: migrate the JS visual stack to CMP clients — a `shared` KMP module (state, timeline logic, API client over the existing `core:domain` models), `desktopApp` and `androidApp` rendering previews natively from `render:cards` Compose sources, and `webApp` js first with wasmJs as a spike (its DOM-less Canvas cannot host CueLib's DOM/SVG previews directly, which is exactly what the fast-compose library preview solves). `studio:server` stays the single backend for every client. **Spike first** (per the §7 rule): one card (`impact-open`) rendered via the library on JVM and compiled for wasmJs, compared against the binary render, before any engine is retired. Compiled shared composables remain an option where scrubbing performance needs them; the interpreter preview is the fast path for generated scene sources.
- **webApp production delivery (2026-12-08).** No separate dev-port mode: the webApp always runs same-origin from the backend port. In production `studio build` is **not** the path — launching the studio downloads the webApp bundle from the matching GitHub Release (`releases/download/v<cli-version>/video-studio-webapp-<cli-version>.zip`, deterministic from the embedded CLI version, so no API lookup), verifies it against the release `checksums.txt` (sha256), extracts it traversal-safely into a per-version cache directory, and serves it from the backend port; offline launches fall back to the cache. SNAPSHOT (development) builds resolve the latest release instead. There is no dedicated build command: developers build the bundle from source with the `:studio:web:build` Gradle task, and a local build, when present, takes precedence over the cache. The release workflow must therefore publish the webApp zip + checksums as assets on every release. The `webApp` is always an API client only: renders/TTS/ASR run server-side via jobs, the browser only previews.
- **API security.** Current posture: loopback bind by default, per-session 256-bit token in `X-Studio-Token` compared in constant time, path confinement on workspace/artifact/asset routes, server-side-only provider secrets, no CORS plugin. Decided hardening, in priority order: **P1** (before tunnel exposure) body-size limits everywhere, per-entry/count limits in zip import, fail-closed non-loopback bind without token; **P2** basic security headers (CSP aligned to the shell, `X-Content-Type-Options`). SSE token transport (headerless `EventSource`) must be decided in the UI unit: short-lived cookie preferred over query-string tokens. No OAuth/JWT/user roles: single-user local tool, per-session token is proportionate. Plain HTTP is acceptable on loopback and behind the Cloudflare tunnel (TLS at the edge); `--public` on a bare LAN without tunnel should warn.

### Phase 5 — Remote

**Delivery:** `ExecutionTarget`, `JobRunner`, `LocalJobRunner`, `ColabJobRunner`, monitor, artifacts, `remote colab`, `job`.

**Acceptance:**
- `colab` stub passes the state machine.
- Heartbeat/reconnection/automatic download.
- Failure downloads diagnostics.
- Manual test on a real Colab session.

### Phase 6 — Full parity

**Status (2026-12-12): complete.** All 47 §16.2 tools have Kotlin equivalents with tests (ports #87–#117 plus the pipeline runner, strict/resume/silent semantics and the board-reproducing `--gate`); the three smoke suites are mapped to JUnit coverage in `odd/tasks/parity-smoke.md`. Differential evidence is per-rule pinning against legacy semantics (incl. CPython-verified difflib/percentile values) on controlled fixtures rather than a side-by-side harness over the legacy checkout.

**Delivery:** 47/47 tools, reports, gates, cron, full `pipeline`, `tui`.

**Acceptance:**
- Differential vs legacy per tool on fixtures.
- 47/47 with tests.
- `pipeline daily --gate` reproduces the board.
- No regressions on the 6 scripts.
- No hardcoded accounts; all tools work with N accounts (including zero where applicable).

### Phase 7 — Hardening and release

**Status (2026-12-12): in progress.** Packaging landed (fat jar + Linux/Windows jpackage app images in every release, checksums merged across jobs, PR #118), Linux arm64 CI leg landed (PR #119; AGP aapt2 is x86_64-only, so the arm leg builds JVM/JS/Wasm + Android Kotlin compilation without resource processing), migration documentation landed (`MIGRATION.md`), v0.2.0 cut and smoke-tested end to end (published fat jar runs and downloads its verified webApp bundle), and `.deb`/`.rpm`/`.msi`/`.exe` installers landed (PR #125, dry-run 48991611810 green on both OSes) and shipped in v0.3.0 (assets and checksums verified against the published release). Remaining: the manual-only verifications listed in `odd/handover-2026-12-11.md` (real Colab session, served-webApp interaction parity).

**Delivery:** packaging, CI matrix, docs, manual, performance, security, release.

**Acceptance:**
- Linux amd64/arm64 and Windows amd64 installers.
- Checksums and release notes.
- `doctor` green on all 3 platforms.
- Migration documentation and command reference.
- Automatic versioning: the release number is computed from Conventional Commits since the last `v*` tag by the repo-owned `scripts/next-version.sh` (no third-party tag/release actions); the tag on `main` is the source of truth and the compiled-in version is fed from it (`-PappVersion=`), never hardcoded.

#### Versioning decision recorded (2026-12-08, pulled forward from Phase 7)

- **Own script chosen** over `mathieudutour/github-tag-action` (a third-party action holding write access to the repo) and `release-please` (permanent release-PR machinery). The script implements SemVer over Conventional Commits — `feat:` minor, `fix:`/`perf:` patch, breaking (`!:`/`BREAKING CHANGE:`) major, with the pre-1.0 rule that while major is 0 breaking also bumps minor. Squash PR titles are the input signal, so the existing squash flow needs no change.
- Releases are manual by design: `.github/workflows/release.yml` runs on `workflow_dispatch` with `dry_run` defaulting to true; only an explicit non-dry run creates the annotated tag on `main` and the GitHub Release (notes generated from PRs/commits). Builds embed the computed version via the `appVersion` Gradle property → `version.txt` resource → `AppVersion.VERSION`, consumed by `version` and `doctor` from one place.
- If a `dev` integration branch is adopted later (§18 Phase 4 deferred decisions), the same script computes over the accumulated `dev` commits and the `dev → main` promotion still squashes into one commit per release on `main`.

---

## 19. Tests

| Level | What it tests | Tool |
|---|---|---|
| Unit | Domain rules, parsers, gates | JUnit5 + kotlin.test |
| Golden | Legacy outputs (JSON/YAML/MD) normalized | Fixtures in `fixtures/legacy` |
| Determinism | Two runs → same hashes | Comparison script |
| Contracts | YAML/JSON round-trip, schemas | kotlinx.serialization + kaml |
| Accounts | CRUD, validation, import/export round-trip, legacy import, zero-account CLI, duplicate id, invalid voice, deterministic bundle | JUnit5 + temp dirs |
| Render | 1 card, 35 cards, chunk boundary, ffmpeg | `fast-compose` + ffprobe |
| Audio | Sine mock, z-ai fixture, audio.cpp fixture, cache | WAV + sha256 |
| Studio | 186 checks, auth, export, tunnel stub, i18n | Playwright |
| Remote | State machine, heartbeat, download | `colab` stub |
| Differential | Legacy Python vs Kotlin on fixtures | Parity script |

**Rules:**
- Each test asserts every observable effect (output, exit code, persisted data).
- One test per requested rule; one non-regression test per touched existing behavior.
- No real network in unit tests; stubs for HTTP/Colab.
- Scratch outside the worktree (`mktemp -d`); clean before finishing.
- Golden tests do not read git history or fixed commits.
- Account tests create accounts in an isolated temporary workspace; no test depends on a default account.

---

## 20. CI/CD and packaging

### 20.1 CI

| Workflow | Runner | Tasks |
|---|---|---|
| `ci.yml` | `ubuntu-latest`, `windows-latest` | `./gradlew build`, tests, `fast-compose` smoke (download with sha256) |
| `ci-arm64.yml` | `ubuntu-24.04-arm` | `./gradlew build`, tests |
| `studio.yml` | `ubuntu-latest` | JS build, Playwright e2e |
| `release.yml` | Linux/Windows matrix | `jpackage`, fat jar, sha256, GitHub Release |

- JDK 21 in CI; Gradle wrapper versioned.
- Gradle and `fast-compose` cache.
- If `ubuntu-24.04-arm` is unavailable, documented fallback: fat jar + note that the native launcher is pending.

### 20.2 Packaging

- `shadowJar` for a portable fat jar.
- `jpackage` with `jlink` for app-image and installers (`.deb`/`.rpm`, `.msi`/`.exe`).
- `fast-compose` and `audio.cpp` are **not bundled**; `doctor` detects them; `install` helps download them with sha256.
- `cloudflared` is external; `doctor` detects it.
- Distribution: zip with `bin/`, `lib/`, `runtime/`, `LICENSE`, `README.md`, checksums.

---

## 21. Security

- Secrets via env (`ZAI_API_KEY`, `OPENAI_API_KEY`, `AUDIOCPP_TOKEN`), never in YAML or logs.
- `.gitignore` for Colab OAuth, `local.properties`, `.env`.
- Studio: per-session token, localhost bind, explicit `--public`, restricted CORS.
- Tunnel: public but unguessable URL + token; rotation per session; close on exit.
- Audio server: Ktor proxy only; never expose `audiocpp_server`.
- Colab: do not upload secrets; env in the bundle only when strictly necessary; delete on exit.
- Logs: redact tokens/absolute paths.
- Dependencies: review licenses (audio.cpp Apache-2.0; models with `commercialUse`).

---

## 22. Risks and mitigations

| Risk | Prob. | Impact | Mitigation |
|---|---|---|---|
| The `fast-compose` interpreter does not support canvas/gradients/base64 fonts for some card | High | High | Early spike with 3 representative cards; static/Chromium fallback only for unsupported cards, documented; do not silence. |
| Compose 1.11.1 (catalog) vs 1.12.2 (`fast-compose`) incompatibility | High | High | Isolate `render/`; align versions; render from source; test jar vs source. |
| Porting 35 cards is large | High | Medium | Dedicated Phase 3; per-card golden; reuse JS in the studio; prioritize cards used by the 6 styles. |
| Audio models: size, license, availability | Medium | Medium | Catalog with `license`/`commercialUse`; user choice; `z-ai` for parity; no download without consent. |
| GPU non-determinism | Medium | Medium | Fixed `--seed`; CPU for parity; cache; document. |
| Colab limits (session, quota, GPU) | Medium | Medium | Heartbeat, resume, auto-download, diagnostics; local fallback. |
| Ephemeral Cloudflare tunnel | Low | Low | Token, warning, close; optional named tunnel. |
| Windows performance (`/mnt/c`) | Medium | Medium | Chunking, draft `--density`, measure; repo on `/mnt/c` for Gradle. |
| Deterministic PDF | Medium | Medium | PDFBox/openhtmltopdf + golden; spike. |
| Mosaic/Compose in the terminal | Low | Low | Isolated module; Mordant fallback. |
| Scope creep from full parity | High | High | Phases, 47/47 table, differential tests; nothing dropped silently. |

---

## 23. Open decisions and proposed defaults

| Decision | Proposed default | Confirm |
|---|---|---|
| arm64 CI runner | `ubuntu-24.04-arm`; fat jar fallback | Yes |
| PDF | `openhtmltopdf` + PDFBox; spike | Yes |
| Native packaging | Fat jar + `jpackage` | Yes |
| Render Compose version | Align with `fast-compose` 0.3.0 (1.12.2) | Yes |
| Default voice | `z-ai` for parity; `audio.cpp` optional | Yes |
| Search | `z-ai function -n web_search`; API optional | Yes |
| Studio auth | Per-session token | Yes |
| Repo name/visibility | `video-studio`, private | Yes |
| Studio UI language | Bilingual EN/ES, browser detection, persisted override | Yes |

---

## 24. Annexes

### 24.1 Glossary

- **Account:** editorial channel (user-defined, zero or more) with seed, voice, recipe, and band.
- **Account bundle:** portable deterministic zip of one account (`account.yml`, `bible.yml`, `series/`, `theme/`, `assets/`, `manifest.json`) used by `account export`/`import`.
- **Bible:** per-account style rules.
- **Series:** episode arc per account.
- **Script:** beats with timing, on-screen text, and voice.
- **Beat:** narrative unit with a time window.
- **Cue:** visual card with parameters and a time window.
- **Package:** complete output (`salidas/<slug>/`).
- **Gate:** check with an exit code.
- **Tanda:** daily/weekly pipeline run.
- **SPF:** samples per frame (800).
- **Card:** `cuelib` visual component.

### 24.2 References

- Legacy payload: `/home/alexander/dev/colab-farm-todo-en-uno_2026-11-23`.
- `fast-compose`: `https://github.com/fast-compose/compose-cli` (v0.3.0).
- `audio.cpp`: `https://github.com/0xShug0/audio.cpp` (Apache-2.0, v0.9.x).
- `colab-cli` fork: `https://github.com/rotalexdev/google-colab-cli`.
- Catalog: `io.github.alexanderrotela20.catalog:version-catalog:1.2.7`.
- Convention plugins: `io.github.alexanderrotela20.convention.*:1.1.8`.

### 24.3 Code style rules

- KDoc on public APIs and non-obvious decisions.
- No inline/trailing comments.
- No mentions of `PLAN.md` in code.
- Domain names in English; all code, tests, reports, and docs in English.
- The only bilingual surface is the studio web UI (English/Spanish).

---

**End of PLAN.**
