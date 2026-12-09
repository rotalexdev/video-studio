# CMP foundation: render:cards KMP + shared Android target and preview (Phase 4/6 pulled forward)

Objective: make the native Compose preview available to every CMP client — convert `:render:cards` to a KMP library (JVM + Android via the AGP 9 `com.android.kotlin.multiplatform.library` plugin), give `:shared` an Android target, and move the scene mapping + preview composable into `:shared` common code. `desktopApp` refactors onto it. No Android app yet (next unit), no behavior change on JVM.
Branch: `feat/cmp-foundation`.
Test runner: Gradle + CI only; Android SDK 37 is installed explicitly in CI (see androidApp unit).

## Specs

S1. `:render:cards` is a KMP library: targets `jvm` (JVM 21) and Android (namespace `com.rotalex.videostudio.render.cards`, compileSdk 37, minSdk 26, JVM 21). Sources move to `commonMain`, tests to `jvmTest`. The card-sources-as-resources bundling for the fast-compose binary (`--source-root` extraction by `core:engine`) keeps working on the JVM variant. The 35 cards use only foundation/Material3/ui APIs (spike audit), so no card code changes.

S2. `:shared` gains the Android target (namespace `com.rotalex.videostudio.shared`, compileSdk 37, minSdk 26) with an `androidMain` CIO client factory mirroring the JVM one. Common code stays free of `java.*` imports.

S3. Shared preview API (commonMain): `PaletteRoles` (the 6 dark-scheme roles the render embeds, mirroring `FramesGenerator.PALETTE_ROLES`), `paletteRolesFromTokens(ThemeTokens)` (dark-scheme subset, canonical order), `themeAccountFor(account, bundled)` (fallback to first bundled), `sceneFromState(state, themeAccount, themeRoles)` (domain cues → render cues mapping), and the `StudioPreview` composable (270x480dp frame hosting `SceneRenderer.render`).

S4. `StudioApiClient.themeTokens(account)`: `GET /api/theme/{account}` decoded to `ThemeTokens`; 404 → null; other failures throw `StudioApiException`. This is how Android/web clients get palettes without the JVM-only theme loader in `core:engine`.

S5. `desktopApp` consumes S3: its local `sceneFromState`/preview box are replaced by the shared builder/composable; theme resolution stays platform-side (bundled loader on JVM). Existing desktop tests updated accordingly.

S6. No regressions: all JVM modules, `:spike:cmp-render` (JVM render + wasm compile), web distribution, and acceptance (real binary rendering from the extracted card sources) stay green.

## Tasks

| ID | Specs | Route | Status | Evidence |
|---|---|---|---|---|
| T1 | S3–S4 | inline | completed | RED run `48287907522`: unresolved shared preview/theme APIs |
| T2 | S1–S4 | inline | completed | Cards KMP (jvm+android+wasmJs), shared Android target, preview API (commits `22507d1`, `d7b975f`, `033484d`) |
| T3 | S5–S6 | inline | completed | desktopApp on shared preview; CI green `48289670286` ; merge on green |

## Log

L1 (user): "Sigue, y si, tenes que instal sdk android 37 y nodejs y eso todo en ci porque no tiene" — continue with androidApp, explicitly installing Android SDK 37 and Node.js in CI.

L2 (assistant): AGP 9 migration path per the kotlin-tooling-agp9-migration skill: KMP libraries use `com.android.kotlin.multiplatform.library` with config inside `kotlin { android { ... } }`; the external catalog already pins AGP 9.2.1, compileSdk/targetSdk 37, minSdk 26. Split into this foundation PR and a following androidApp PR (app module + CI SDK/Node setup).

L3 (assistant): GREEN with all jobs passing, including acceptance (binary still renders from extracted card sources after the KMP move) and wasmJs compiles of `:render:cards` and `:shared`. Fixes along the way: `@Preview` tooling artifact belongs in cards commonMain; `:shared` needs the Compose plugins now that `StudioPreview` lives there (compiler inline error otherwise).
