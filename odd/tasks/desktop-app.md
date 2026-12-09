# Desktop app: first CMP client with native card preview (Phase 4/6 pulled forward)

Objective: a Compose Desktop application consuming `:shared` + the studio API, rendering the live preview natively from `render:cards` (the same Compose motor that produces MP4 frames) instead of the JS engines. First concrete CMP client; Android/web follow on the same shared state/client.
Branch: `feat/desktop-app`.
Test runner: Gradle + CI only; GUI is compile-verified and render-captured headlessly (Skiko) in tests, never opened locally.

## Specs

S1. `:desktopApp` module (JVM + JetBrains Compose, Compose Multiplatform 1.11.1 from the external catalog) depends on `:shared`, `:core:domain`, `:core:engine` and `:render:cards`. `main` opens a window titled Video Studio; base URL/token come from `--url`/`--token` args or `VIDEO_STUDIO_API_URL`/`VIDEO_STUDIO_TOKEN` env (defaults `http://127.0.0.1:8080` / none).

S2. `DesktopStudioApp` composable: Material3 shell with project list (loaded from `StudioApiClient.listProjects()` when `loadOnStart`), cue list (click selects the cue and moves the playhead to its first frame), cue text editor (applies `StudioState.editCueText`), undo/redo buttons wired to the shared state stacks, Save (PUT via API then `markSaved`), playhead slider, and zoom in/out controls showing the current factor.

S3. Native preview: the selected frame renders `SceneRenderer.render(scene, playheadFrame, CardRegistry)` inside a 270x480dp frame — the same composables the fast-compose binary renders for MP4 frames. `sceneFromState` maps the `StudioProject` to a cards `Scene`, resolving the theme via `ThemeTokensLoader` with fallback to the first bundled account for unknown accounts.

S4. Headless render test: `DesktopStudioApp` with a preloaded state and `loadOnStart=false` captures a non-blank PNG via `ImageComposeScene` (Skiko natives pinned to Compose 1.11.1), run on Ubuntu and Windows in CI.

S5. No backend changes and no regressions: `:shared`, domain conversion, spike module, web distribution and acceptance stay green.

## Tasks

| ID | Specs | Route | Status | Evidence |
|---|---|---|---|---|
| T1 | S2–S4 | inline | completed | RED run `48277452921`: unresolved `sceneFromState`/`DesktopStudioApp` |
| T2 | S1–S3 | inline | completed | `:desktopApp` module, window entry, native preview (commits `c4a18af`, `b821de7`) |
| T3 | S1–S5 | inline | completed | CI green `48278504893` (Ubuntu+Windows+acceptance, incl. headless render); PR; merge on green |

## Log

L1 (user): "Sigue" — continuing the CMP client sequence after the shared extraction: desktopApp first, with native `render:cards` preview.

L2 (assistant): External catalog pins Compose Multiplatform 1.11.1 (same resolution fast-compose 0.3.0 produces), so the spike's Skiko 0.144.6 natives pairing carries over unchanged for the headless render test.

L3 (assistant): GREEN `48278504893`. One mapping fix along the way: domain `SceneCue` and render-cards `SceneCue` are distinct types, so `sceneFromState` maps field-by-field (the same conversion `FramesGenerator` encodes as literals). The headless capture polls until pixels are drawn, same lesson as the spike.
