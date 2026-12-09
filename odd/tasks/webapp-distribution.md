# WebApp distribution switch: executable packaging + release asset (Phase 4)

Objective: package the webApp as a browser executable (js + wasmJs) and switch the release zip asset from the Kotlin/JS shell distribution to the webApp distribution, so `WebAppDelivery` downloads and serves the CMP client. The current shell remains the parity baseline until the webApp reaches it.
Branch: `feat/webapp-distribution`.
Test runner: Gradle + CI only; dist structure is verified by the CI distribution guard on Ubuntu and Windows.

## Specs

S1. `:webApp` browser executables: js and wasmJs both `binaries.executable()`. Production JS/Wasm compilations are serialized after `:studio:web`'s production compile (two concurrent production JS compiles OOM-ed a CI runner; the wasm yarn-lock store task stays disabled from the webApp unit).

S2. Serving compatibility: the CMP executable dist carries no `index.html` (verified in CI), so webApp authors its host page in both targets' resources with absolute `/assets/webApp.js` refs — compatible with the existing server routes (`/` → index, `/assets/*` → bundle files, Skiko wasm/chunks resolve relative to the script URL) with no server change.

S3. Release workflow packages the **webApp js distribution** as `video-studio-webapp-<version>.zip` (+ `checksums.txt`) instead of the Kotlin/JS shell distribution. Dry runs still build everything and prepare the asset without publishing.

S4. CI distribution guard also asserts the webApp js dist `index.html` exists and lists the wasm dist output.

S5. No regressions: studio:web shell serving, delivery download/cache behavior, desktop/Android/spike modules and acceptance stay green.

## Tasks

| ID | Specs | Route | Status | Evidence |
|---|---|---|---|---|
| T1 | S1, S4 | inline | completed | Executables on + serialized compiles; dist inspected in CI (run `48398427841`): bundles present, no generated index.html |
| T2 | S2 | inline | completed | Authored host pages (js+wasm resources) with absolute /assets refs |
| T3 | S3 | inline | completed | Release workflow DIST now the webApp js productionExecutable (`f6a72a9`) |
| T4 | S1–S5 | inline | completed | CI green `48400837962` (Ubuntu+Windows+acceptance incl. dist assertions); PR; merge on green |

## Log

L1 (assistant): Previous unit deferred executable packaging for two measured reasons: two production JS compilations OOM-ed an Ubuntu CI runner (GC overhead in `:studio:web:compileProductionExecutableKotlinJs`), and the Windows `kotlinWasmStoreYarnLock` validation race (now disabled at the root). Serializing production compiles after `:studio:web` addresses the memory peak; packaging proof comes from the CI guard listing the real dist tree.

L2 (assistant): Dist inspection (run `48398427841`): js and wasmJs productionExecutable dirs contain bundles (webApp.js, skiko.wasm, chunks, composeResources) but no index.html. Resolved by authoring the host page per target with absolute `/assets/` refs; the existing server routes serve it unchanged. Release zip now packages the webApp js dist.
