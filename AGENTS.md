# AGENTS.md — video-studio

Instruction contract for any agent working in this repo. Read this file
first, then load the matching skills (§2), then touch code. Authored
artifacts are **English** (code, docs, tests, commits); chat with the
owner is Spanish. Sources of truth: `PLAN.md`, `README.md`,
`MIGRATION.md`, the workflows in `.github/workflows/`, and the code.

## 1. Project snapshot

Kotlin/JVM rewrite of the Colab-Farm video pipeline. JDK 21, checked-in
Gradle **9.6.1** wrapper only (never install a separate Gradle).

| Area | Modules |
|---|---|
| Core | `:core:domain`, `:core:accounts`, `:core:data`, `:core:engine` |
| Render | `:render:cards` (fast-compose source-rendered cards) |
| Studio | `:studio:server`, `:studio:web` (Ktor server + web client) |
| Apps | `:cli` (Clikt), `:shared`, `:desktopApp`, `:androidApp`, `:webApp` (JS/Wasm) |
| Other | `:remote` (Ktor client/Colab), `:tui` (Mosaic), optional `:spike:cmp-render` (`-PincludeSpike=true` only) |

Stack facts: **JUnit Jupiter** tests (NOT Kotest), Ktor 3.6.2
server/client, kotlinx-serialization, kaml YAML, Clikt CLI, Mosaic TUI,
Mordant fallback. App version lives **only** in `appVersion`
(`gradle.properties`); releases override with `-PappVersion=...` and
compute the number via `scripts/next-version.sh`. Release/nightly
packaging (jpackage deb/rpm/msi/exe) is CI work (`release.yml`,
`nightly.yml`), never a local default.

## E2E routing (owner-stated — verified against this repo)

| Surface | Runner | Verified location | Skill |
|---|---|---|---|
| Web E2E | Playwright library script | `e2e/web/run.mjs` (`node run.mjs`), driven by `.github/workflows/e2e.yml` `web` job | `webapp-testing` ONLY — never `maestro` |
| Web parity | Playwright Test | `parity/` (`npx playwright test`), `.github/workflows/ci.yml` `parity` job | `webapp-testing` |
| Mobile/Android E2E | **No Maestro in this repo** (verified: no `.maestro` flows, no `maestro` CLI invocation anywhere — only skill-registry mentions) | Current gate is an inline bash/`adb`/`uiautomator` script in `.github/workflows/e2e.yml` `android` job; launch proof in `android-smoke.yml` | `maestro` is the owner-routed skill for mobile E2E work, but do not invent Maestro flows/paths; if Maestro is adopted, version the flows + invocation and update this file |

Never load `webapp-testing` for mobile tasks; never load `maestro` for
web tasks.

## 2. Mandatory skill-loading protocol

Before reading, writing, reviewing, or testing code:

1. Match the task (files + intent) against §3–§4.
2. **Load the full `SKILL.md`** at the exact global path listed (use the
   `skill` tool with the skill id, then read the file if needed).
3. When delegating, pass **only** matching paths under a
   `## Skills to load before work` heading; tell the subagent to load
   each before task work. Never copy global skills into this repo.
4. If nothing matches, proceed without skill injection and report
   `skill_resolution: none`.

## 3. ALWAYS load for code changes

| Skill | Global path | Repo fact |
|---|---|---|
| `kotlin-quality-gate` | `/root/.config/opencode/skills/kotlin-quality-gate/SKILL.md` | Run its `assets/ci_gate.py --root .` yourself; never ask the user |
| `ktlint-spotless` | `/root/.config/opencode/skills/ktlint-spotless/SKILL.md` | Formatter is **ktlint via build-logic ONLY** (plugin `org.jlleitschuh.gradle.ktlint` 15.0.1 in `build-logic`); never add Spotless or a second formatter |
| `detekt` | `/root/.config/opencode/skills/detekt/SKILL.md` | detekt 1.23.8; shared `config/detekt/detekt.yml`, per-module baselines, wired into `check` by `videostudio.lint` |
| `kover` | `/root/.config/opencode/skills/kover/SKILL.md` | CI: `koverVerify` + `koverXmlReport`; thresholds only from measured baselines (`build-logic` `videostudio.coverage`) |

## 4. Load when touching that area

| Skill | Global path | Load when |
|---|---|---|
| `webapp-testing` | `/root/.config/opencode/skills/webapp-testing/SKILL.md` | **Web E2E only**: `e2e/web` and `parity/` Playwright runs, browser/viewport checks |
| `maestro` | `/root/.config/opencode/skills/maestro/SKILL.md` | **Mobile/Android E2E only** (see verified-reality note above) |
| `ktor-server` | `/root/.config/opencode/skills/ktor-server/SKILL.md` | Any Ktor module: `:studio:server`, `:studio:web`, `:remote` |
| `compose-agent` | `/root/.config/opencode/skills/compose-agent/SKILL.md` | Compose UI in `:shared`, `:desktopApp`, `:androidApp`, `:webApp` |
| `fast-compose` | `/root/.config/opencode/skills/fast-compose/SKILL.md` | Render pipeline, previews, acceptance renders (`:render:cards`) |
| `card-3d-motion` | `/root/.config/opencode/skills/card-3d-motion/SKILL.md` | 3D/motion render cards (global-only skill; never vendor into the repo) |
| `mockk` | `/root/.config/opencode/skills/mockk/SKILL.md` | Only modules declaring it: `:core:engine`, `:remote`, `:studio:server` |
| `turbine` | `/root/.config/opencode/skills/turbine/SKILL.md` | Only `:remote` Flow tests |
| `adaptive` | `/root/.config/opencode/skills/jetpack-compose/adaptive/SKILL.md` | Responsive-window / adaptive layout work only |
| `material-3` | `/root/.config/opencode/skills/material-3/SKILL.md` | Material component/theme work only |
| `work-unit-commits` | `/root/.config/opencode/skills/work-unit-commits/SKILL.md` | Always, when committing |
| `branch-pr` / `github-pr` | `/root/.config/opencode/skills/branch-pr/SKILL.md` · `/root/.config/opencode/skills/github-pr/SKILL.md` | Creating/opening/preparing PRs |
| `chained-pr` | `/root/.config/opencode/skills/chained-pr/SKILL.md` | Only when a PR would exceed ~400 changed lines |

## 5. Quality gates (exact; skill rules live in `kotlin-quality-gate`)

Detect pins and replicate workflow commands first. Format-apply the
changed scope **before** format-check; revert unrelated formatter hunks.

| Gate | Exact command / source |
|---|---|
| Build + tests + lint | `./gradlew build` (Windows: `.\gradlew.bat build --max-workers=2`) — `.github/workflows/ci.yml` |
| Version script | `bash scripts/next-version-test.sh` |
| Coverage | `./gradlew koverVerify koverXmlReport` (Linux CI leg) |
| Android release | `./gradlew :androidApp:assembleRelease` |
| Render acceptance | `:core:engine:test --tests "*RealRenderAcceptanceTest*"`, `:spike:cmp-render:jvmTest` with `-PincludeSpike=true`, `:render:cards:jvmTest --tests "*CardGoldenTest*"` (ci.yml `acceptance` job) |
| Web E2E | `node run.mjs` in `e2e/web` (e2e.yml) · `npx playwright test` in `parity/` (ci.yml) — the repo commands only |
| Mobile E2E | The verified `adb` script in `e2e.yml`/`android-smoke.yml` — there is no Maestro invocation to run (see §1 routing) |
| arm64 CI | `.github/workflows/ci-arm64.yml` — full `./gradlew build` is **blocked** there by AGP x86_64-only bits; run its scoped task list instead |

Never fake green: no silent threshold, baseline, or golden changes;
zero tests executed = failure (empty green); unverified is said
plainly with the exact CI task to run. Golden diffs in
`:render:cards` are reviewed deliberately — record, inspect, verify in
CI; never `UPDATE_GOLDENS` unseen to silence red.

## 6. Project-specific traps

| Trap | Rule |
|---|---|
| Version pins | May live in `build-logic/gradle/libs.versions.toml` (detekt/ktlint/Kover plugins) or the remote `rootLibs` catalog (`settings.gradle.kts`) — check both before claiming any version |
| Skiko 0.148.2 | Root `build.gradle.kts` **forces** Skiko 0.148.2 (Compose/Skiko export mismatch, documented in comments): do not remove or "clean up" |
| Wasm yarn.lock tasks | `kotlinWasmStoreYarnLock`/`kotlinStoreYarnLock` are **disabled on purpose** (root comment); do not re-enable, and do not tighten repository modes against the settings note in `settings.gradle.kts` |
| Goldens | Reviewed diffs (see §5); interpreter-output quirks in goldens are locked truth, not bugs to fix in cards |
| Version | Only `appVersion` in `gradle.properties`; never bump it in code, docs, or manifests |
| Comments | KDoc only — no inline/trailing comments, no `PLAN.md` mentions in code (PLAN §3) |

## 7. Explicitly NOT default in this repo

| Skill | Rule here |
|---|---|
| `kotest` | Never by default (JUnit Jupiter); load only for an explicit migration task |
| `pitest`, `paparazzi-roborazzi` | Not dependencies of this repo (absent); load `paparazzi-roborazzi` only for golden record/verify discipline by analogy |
| `maestro` / `webapp-testing` | Cross-surface use is forbidden (§1 routing) |
| `lutter_*` (all) | Different project — never load here |
| `material3-design-picker` | Only when the owner explicitly asks to explore design options |
| `kotlin-tooling-agp9-migration` | Only for AGP 9 / KMP-library build issues |
| `android-cli` | Only for SDK/device/smoke tasks |
| Everything else (`camerax`, `go-testing`, `media3-cast-integration`, …) | Never load irrelevant skills; if it does not match §3–§4, it does not load |
