# Studio web shell + i18n + static serving (Phase 4)

Objective: The first web shell — `:studio:web` Kotlin/JS app (DOM via kotlinx.html, localized EN/ES, token entry, projects list from the API) served by `:studio:server` static routes, plus `studio build` to produce the distribution.
Branch: `feat/studio-web`.
Delivery strategy: `ask-on-risk`.
Test runner: Gradle `test` (JUnit 5 + ktor test host for the server; the JS app is compile-verified) via GitHub CI only; no toolchain is installed or run on the recovery machine.

## Specs

S1. "`studio/web`: Kotlin/JS (browser target), `kotlinx.html`, `kotlinx.serialization`, `kotlinx.coroutines`." and "`studio/server`: Ktor; serves static assets, API, SSE, auth, and tunnel." (§14.1) This unit ships the shell + static serving; live preview/timeline parity is later units.
S2. i18n (§14.4): "The studio UI is **bilingual: English and Spanish only**", detect from `navigator.language(s)` (`es*` → Spanish, else English), persisted override in `localStorage` wins, strings live in `i18n/en.json` and `i18n/es.json` with no hardcoded UI copy in components. The JSON files ship as server resources served at `/assets/i18n/<lang>.json`.
S3. Static routes (§14.5): `GET /` studio shell, `GET /assets/*` static assets — served from the web distribution directory when built (`studio build`), traversal-safe; without a build, `/` answers a JSON 404 saying the shell is not built. Static assets are public (the shell prompts for the token client-side and stores it in `localStorage`).
S4. Shell scope v1: localized title, EN/ES toggle (persisted), token entry (persisted), projects list fetched from `/api/projects` with the token header, empty state when there are no projects (create/import actions land with the accounts/projects UI units). No hardcoded UI copy: every visible string comes from the i18n JSONs (with a tiny embedded English fallback if the fetch fails).
S5. No build runs on the recovery machine (see Engram `policy/no-installs-this-machine`); verification is GitHub CI `gradlew build` on Ubuntu and Windows (the JS app compile-verifies there) plus ktor test-host tests for the static/i18n routes.

## Tasks

| ID | Spec | Route | Status | Evidence |
|---|---|---|---|---|
| T1 | S3, S5 | inline | completed | RED runs `48074812955`…`48077176093` during bring-up (plugin classpath, JS DSL, Node setup) |
| T2 | S3 | inline | completed | Server static routes + i18n resources (commits `b51efcf`…`d2736cf`) |
| T3 | S1, S2, S4 | inline | completed | `:studio:web` Kotlin/JS shell (DOM, i18n, token, projects list), library binaries (commit `b51efcf`) |
| T4 | S3 | inline | deferred | `studio build` distribution packaging moves to the next unit (webpack needs Node resolution vs settings repositories mode; compile-verified library output ships now) |
| T5 | S1–S5 | inline | completed | CI green Ubuntu+Windows + acceptance (`48108786811`) |

## Log

L1 (user, verbatim, 2026-12-08): "Si" — proceed with the next Phase 4 unit (web shell) after auth.
L2 (assistant): Scope kept server-first and headless-testable like the previous units: static serving + i18n endpoints get ktor test-host tests; the JS shell itself is compile-verified in CI and visually exercisable once built (`studio build` + `serve`). Engine JS copies (cuelib/captionkit/posterkit/m3kit from the recovered payload) and timeline parity are separate later units.
L3 (assistant): Bring-up took several CI cycles, each exposing the next layer: kotlin-multiplatform plugin classpath conflict (fixed by declaring it `apply false` at root), the Kotlin 2.4 `js { browser(); binaries.executable() }` DSL shape, Node.js setup vs `FAIL_ON_PROJECT_REPOS` (settings switched to `PREFER_SETTINGS` with the Node distribution Ivy repo declared in settings), then the detached-configuration resolution still not searching that repo (→ library binaries for now: `build` compile-verifies the shell with no Node/webpack in the graph; executable distribution packaging is the next unit). JS DOM globals now come from `kotlinx-browser` 0.6.1 (local catalog); `Dispatchers.Main` replaced the non-existent top-level `Main`; `Response.status` is `Short`. Server side: static routes (`/`, `/assets/{path...}` traversal-guarded) and `/assets/i18n/{lang}.json` from classpath resources — two bugs fixed along the way (route param captured `es.json` whole → strip suffix in handler; `ClassLoader.getResourceAsStream` must not start with `/`). GREEN: CI run `48108786811` — build Ubuntu+Windows and acceptance all success. No local build was run per `policy/no-installs-this-machine`.
