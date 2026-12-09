# Web app: Compose Multiplatform client (js + wasmJs) (CMP step)

Objective: a `webApp` KMP module (js + wasmJs browser executables) rendering the studio with the shared state/client and the compiled native card preview — the target replacement for the Kotlin/JS shell. This unit proves both targets compile/link in CI and the entry points run the shared UI; distribution switching (release zip contents) and full parity follow once the shell reaches it.
Branch: `feat/web-app`.
Test runner: Gradle + CI only; no browser is launched in CI (browser test tasks disabled, compile/link is the proof this unit).

## Specs

S1. `:webApp` KMP module: `js` and `wasmJs` compile/link targets (executable packaging follows with the distribution switch — two production JS executables OOM the CI runners, and the Windows `kotlinWasmStoreYarnLock` task fails with executable packaging, while plain compilation is spike-proven), commonMain depending on `:shared` and `:core:domain` with JetBrains Compose UI/foundation/material3. Browser test execution is disabled (no test sources in this unit).

S2. `WebStudioApp` (commonMain): the shared studio shell for the browser — project load/select, cue list, text editing against `StudioState`, undo/redo, save, playhead slider, zoom, theme resolution via the API (`listThemeAccounts`/`themeTokens`), and the native `StudioPreview`. It takes an injected `StudioApiClient`; the default base URL is empty (same-origin relative paths).

S3. Platform entry points: js `main` uses `CanvasBasedWindow` with the Ktor JS engine and reads the session token from `localStorage` (`studio.token`, same key as the current shell); wasmJs `main` uses `ComposeViewport`. Both wrap content in Material3.

S4. `js` targets added to `:core:domain`, `:render:cards` and `:shared` so the web variants resolve; no source changes expected beyond build files (all three are already common-code clean).

S5. Release-asset switch is explicitly out of scope: the release zip still packages the current shell distribution until the webApp reaches parity (tracked in the log). No regressions: desktop, Android, spike, studio:web and acceptance stay green.

## Tasks

| ID | Specs | Route | Status | Evidence |
|---|---|---|---|---|
| T1 | S1–S3 | inline | completed | RED run `48304616607`: `:shared is not configured for JS usage` (library js/wasm browser() configuration missing) |
| T2 | S1–S4 | inline | completed | js/wasm targets on domain/cards/shared, `WebStudioApp`, ComposeViewport entries (commits `49a8662`..`5736f95`) |
| T3 | S1–S5 | inline | completed | CI green `48315157417` (Ubuntu+Windows+acceptance); PR; merge on green |

## Log

L1 (user): "Sigue" — continuing the CMP client sequence after androidApp: webApp next.

L2 (assistant): Preview strategy on web is the compiled path, not the interpreter: `StudioPreview` renders the compiled `render:cards` composables, which works identically on js/wasmJs Canvas. `FastComposePreview` remains for dynamic generated-source previews (spike-proven) when the editor needs to show uncompiled scenes.

L3 (assistant): Iteration findings: JS/Wasm library modules need `browser()` configured to join the npm root project; `runBlocking` does not exist on JS/Wasm so the API client tests moved to `jvmTest`; the Ktor engine is `Js` inside `ktor-client-core` for js/wasm (no separate client-js dependency); `ComposeViewport` replaced `CanvasBasedWindow` on both entries (experimental API opt-in); wasm executable packaging deferred (see S1).
