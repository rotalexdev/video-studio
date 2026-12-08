# Studio build: executable web distribution (Phase 4)

Objective: Deferred packaging unit from `studio-web` — produce the executable Kotlin/JS shell distribution (webpack) and expose `studio build`, so `serve` can serve a real production shell.
Branch: `feat/studio-build`.
Test runner: Gradle `test` (JUnit 5 + kotlin.test) via GitHub CI only; no toolchain is installed or run on the recovery machine.

## Specs

S1. "`studio build/serve`" (§10.1 command tree; §14.1 delivery). `studio build` builds the web distribution through the workspace Gradle wrapper, prints the resulting assets directory, and exits `0`. Without a wrapper (source checkout absent) it exits `5`; when the Gradle build fails it exits `4`; when the build succeeds but no `index.html` exists it exits `5`.

S2. "`studio/web`: Kotlin/JS (browser target)" (§14.1) produces an executable browser binary: `js { browser(); binaries.executable() }` plus a webpack `outputFileName` of `studio.js`, and a `src/jsMain/resources/index.html` shell that loads `/assets/studio.js` and `/assets/style.css`. The root `build` assembles the distribution on Ubuntu and Windows.

S3. "`GET /assets/*` Static assets (JS, CSS, fonts)" (§14.5). The existing server static routes serve the distribution built by `studio build`: `/` answers `index.html` from the distribution directory, `/assets/{path...}` answers distribution files (traversal-safe), and `/assets/i18n/{lang}.json` keeps serving the bundled EN/ES strings. `serve` and `studio serve` discover the distribution under `studio/web/build/dist` and print it.

S4. Settings resolution: the Kotlin/JS plugin's Node.js distribution repository must resolve. The previous `RepositoriesMode.PREFER_SETTINGS` makes Gradle 9 fail with "repository ... was added by unknown code", so the mode restriction is removed while settings repositories stay declared.

S5. No regressions: projects CRUD, token auth, i18n routes, real-binary acceptance, and the existing CLI commands stay green on Ubuntu, Windows, and the acceptance job.

## Tasks

| ID | Specs | Route | Status | Evidence |
|---|---|---|---|---|
| T1 | S1, S3 | inline | completed | RED run `48114777777` (unresolved `StudioBuild`); OS-neutral fix after Windows-only failures |
| T2 | S1, S3 | inline | completed | `StudioBuild`, `studio build` / `studio serve`, `serve` discovery (commits `b3f5088`, `9ab7a9b`, `1744346`) |
| T3 | S2, S4 | inline | completed | Executable binaries + webpack `studio.js` + `index.html`/`style.css`; repositories-mode fix (commit `b3f5088`) |
| T4 | S1–S5 | inline | completed | CI green `48117778433` (Ubuntu+Windows+acceptance) incl. distribution guard; README updated |

## Log

L1 (user, verbatim): "segui" / "sigue" — continue Phase 4 without stopping for non-blocking decisions.

L2 (assistant): Chose packaging next because it unblocks browser-based verification for every later studio unit. Re-read the failed bring-up run `48080199119`: the failure is Gradle 9's `PREFER_SETTINGS` guard ("repository ... was added by unknown code"), not the Node download itself, so the clean fix is removing the repositories-mode restriction and restoring `binaries.executable()`.

L3 (assistant): `StudioBuild` is a pure object so the CLI command is unit-testable without running Gradle (missing wrapper, executor exit codes, missing `index.html`, nested webpack assets directory). The command runs `:studio:web:build` in the workspace root through `gradlew` (`cmd /c gradlew.bat` on Windows) and reuses the same helper as `serve` to locate the built `index.html`.

L4 (assistant): The S4 hypothesis was right: removing the repositories-mode restriction let the Kotlin/JS plugin resolve its Node.js distribution with the default mode, and `jsBrowserProductionWebpack` emitted `studio.js` (278 KiB) on Ubuntu and Windows. `js { browser(); binaries.executable() }` plus `commonWebpackConfig { outputFileName = "studio.js" }` keeps the shell's `index.html` and `style.css` copied into `build/dist/js/productionExecutable`; the CI "Verify web distribution" step now asserts those three files exist. The serve KDoc first failed compile with "Unclosed comment": Kotlin block comments nest, and a `/assets/*` mention inside the KDoc opened a nested comment. GREEN: CI run `48117778433` — build Ubuntu+Windows, acceptance, and the distribution guard all success. No local build was run per `policy/no-installs-this-machine`.
