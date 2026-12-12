# Audit lote 2 (2026-12-12, base commit 2d2f00b): S-M findings + two medium tasks

Objective: close the second audit batch in order, one commit/PR per item, verifying each claim against evidence first. The external `rootLibs` version catalog is the project owner's and is NOT modified. No local Gradle runs on this machine; CI is the verification.
Branch per item: `fix/android-release-hardening`, then JS reproducibility, build-logic convention plugins, lint/coverage.

## Specs

S1. **Android release hardened:** release minify + shrinkResources with targeted keeps; token out of intent extras/args into Keystore-backed app-private storage (never logs, never URL); emulator default 10.0.2.2 debug-only; release without stored endpoint shows a clear configuration state. Verified with a real release build (assembleRelease in CI) plus an emulator launch smoke of the minified APK.
S2. **JS/Wasm reproducibility:** committed lockfile if the tooling supports it; manual @js-joda/core resolution removed or justified in writing; configuration cache `problems=fail` with whatever it exposes fixed; production web build time measured as a baseline in the commit/evidence.
S3. **Build-logic convention plugins:** an included `build-logic` build providing the convention plugins the modules actually share, applied where the configuration is genuinely identical today.
S4. **Lint + coverage with prior research:** comparison written in `docs/` (detekt/ktlint/Spotless/others: coverage of format/style/complexity/smells, KMP + source-set support, baseline adoption, Gradle/configuration-cache fit, speed on 50,132 LOC, maintenance/latest release, rootLibs coexistence) with a verdict; then the winner implemented via S3 convention plugins with a generated baseline, a CI gate, and Kover at a soft threshold set from measured coverage.

## Tasks

| ID | Specs | Route | Status | Evidence |
|---|---|---|---|---|
| T1 | S1 | inline | pending | assembleRelease CI step + emulator smoke workflow + resolver unit tests |
| T2 | S2 | inline | pending | lockfile / manual resolution disposition / problems=fail / measured web build time |
| T3 | S3 | inline | pending | build-logic convention plugins applied |
| T4 | S4 | inline | pending | docs/ comparison + winner implementation + baseline + CI gate + kover threshold |

## Log

L1 (assistant): Item 1 claims verified: release isMinifyEnabled=false with no shrinkResources (androidApp/build.gradle.kts:19-26); token+URL arrive as intent extras (MainActivity.kt:18-19); emulator default appears in both MainActivity fallback and AndroidStudioApp parameter default. The shared client already sends the token only as the X-Studio-Token header (StudioApiClient.kt:118), never in a URL. No new dependency needed for secure storage: Android Keystore + JCA are platform APIs, and the external rootLibs catalog stays untouched.
