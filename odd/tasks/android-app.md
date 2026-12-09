# Android app: Compose client on the shared foundation (CMP step)

Objective: the second concrete CMP client — a Compose Android app consuming `:shared` (state + API client) and rendering previews natively via the shared `StudioPreview`, talking to the existing `studio:server` backend. CI installs Android SDK 37 + Node.js explicitly because the runners do not guarantee them.
Branch: `feat/android-app`.
Test runner: Gradle + CI only; verification is `assembleDebug` in CI on Ubuntu and Windows (no emulator in this unit).

## Specs

S1. `:androidApp` application module (AGP 9.2.1 `com.android.application` + Compose; **no** `org.jetbrains.kotlin.android` plugin — AGP 9 built-in Kotlin): namespace/applicationId `com.rotalex.videostudio.androidapp`, compileSdk 37, targetSdk 37, minSdk 26, `versionName` from the `appVersion` Gradle property, `versionCode` 1, `buildFeatures.compose = true`. Depends on `:shared` (android variant) and the Compose BOM/activity-compose 1.13.0.

S2. `MainActivity` (ComponentActivity) hosts `AndroidStudioApp`: backend URL/token from intent extras (`api_url`, `token`), defaulting to `http://10.0.2.2:8080` (emulator host alias). The UI mirrors the desktop flows on the shared state: project load from the API, cue selection, playhead slider, cue text edit, undo/redo, save. Theme palettes resolve from the API (`themeTokens` + `listThemeAccounts`, added to `StudioApiClient` in this unit) with the first bundled account as fallback.

S3. Manifest declares the launcher `MainActivity` (exported) and the `INTERNET` permission; nothing else.

S4. CI build jobs (both OSes) explicitly install Node.js 22 (`actions/setup-node@v4`) and Android SDK 37 (`android-actions/setup-android@v3` with `platforms;android-37 build-tools;37.0.0`) before the Gradle build, since the runners do not guarantee them.

S5. Shared client gains `listThemeAccounts()` (`GET /api/theme` → accounts list) with a MockEngine test; unknown/empty responses degrade to an empty list. No other shared changes in this unit.

S6. No regressions: desktop app, spike module, web distribution and acceptance stay green; `assembleDebug` must pass on Ubuntu and Windows.

## Tasks

| ID | Specs | Route | Status | Evidence |
|---|---|---|---|---|
| T1 | S1–S3 | inline | completed | `:androidApp` module, manifest, activity + UI (commits `81bbe2a`, `80df27e`) |
| T2 | S4–S5 | inline | completed | CI SDK 37 + Node setup (commits `0afbdc6`, `1455151`, `471cff0`); `listThemeAccounts` + test |
| T3 | S1–S6 | inline | completed | CI green `48297899984` (Ubuntu+Windows+acceptance incl. assembleDebug); PR; merge on green |

## Log

L1 (user): "Sigue, y si, tenes que instal sdk android 37 y nodejs y eso todo en ci porque no tiene" — continue with androidApp, explicitly installing Android SDK 37 and Node.js in CI.

L2 (assistant): AGP 9 path per the kotlin-tooling-agp9-migration skill: pure Android app module (Path B shape — `com.android.application`, no kotlin-android plugin, built-in Kotlin), KMP libraries already converted in the foundation unit. External catalog pins AGP 9.2.1 / compileSdk 37 / minSdk 26; activity-compose 1.13.0 pinned locally (latest stable on Google Maven).

L3 (assistant): GREEN `48297899984`. Iteration findings: (1) AGP 9.2.1 + KGP needs the Android plugins declared `apply false` at the root or applying `com.android.application` fails generating `KotlinAndroidTarget` against the removed `BaseVariant` (classloader issue, fixed in root build file); the JetBrains Compose plugin is not applied in the pure Android module (compiler plugin + BOM only). (2) SDK 37 is a preview platform: the image sdkmanager cannot list it, but fresh cmdline-tools install it or the platform is already present; AGP also auto-downloads it during the build (proven by the foundation unit). The CI step is therefore verify-or-install and never overrides a working ANDROID_HOME with an empty root. (3) `core:domain` types used in androidApp signatures need a direct dependency (shared exposes it as `implementation`).
