# WebApp distribution switch: executable packaging + release asset (Phase 4)

Objective: package the webApp as a browser executable (js + wasmJs) and switch the release zip asset from the Kotlin/JS shell distribution to the webApp distribution, so `WebAppDelivery` downloads and serves the CMP client. The current shell remains the parity baseline until the webApp reaches it.
Branch: `feat/webapp-distribution`.
Test runner: Gradle + CI only; dist structure is verified by the CI distribution guard on Ubuntu and Windows.

## Specs

S1. `:webApp` browser executables: js and wasmJs both `binaries.executable()`. Production JS/Wasm compilations are serialized after `:studio:web`'s production compile (two concurrent production JS compiles OOM-ed a CI runner; the wasm yarn-lock store task stays disabled from the webApp unit).

S2. Serving compatibility: the extracted bundle must work from the existing server routes (`/` → `index.html`, `/assets/*` → bundle files). If the generated `index.html` uses relative asset URLs, the server gains a root-level static fallback for bundle files (registered after the API routes, traversal-safe), or the packaging rewrites refs — decided from the actual dist output in CI, recorded in the Log.

S3. Release workflow packages the **webApp js distribution** as `video-studio-webapp-<version>.zip` (+ `checksums.txt`) instead of the Kotlin/JS shell distribution. Dry runs still build everything and prepare the asset without publishing.

S4. CI distribution guard also asserts the webApp js dist `index.html` exists and lists the wasm dist output.

S5. No regressions: studio:web shell serving, delivery download/cache behavior, desktop/Android/spike modules and acceptance stay green.

## Tasks

| ID | Specs | Route | Status | Evidence |
|---|---|---|---|---|
| T1 | S1, S4 | inline | pending | Executables on, serialized compiles, guard inspection in CI logs |
| T2 | S2 | inline | pending | Serving fix if generated index needs it |
| T3 | S3 | inline | pending | Release zip switches to the webApp dist |
| T4 | S1–S5 | inline | pending | CI green Ubuntu+Windows+acceptance; docs; PR; merge on green |

## Log

L1 (assistant): Previous unit deferred executable packaging for two measured reasons: two production JS compilations OOM-ed an Ubuntu CI runner (GC overhead in `:studio:web:compileProductionExecutableKotlinJs`), and the Windows `kotlinWasmStoreYarnLock` validation race (now disabled at the root). Serializing production compiles after `:studio:web` addresses the memory peak; packaging proof comes from the CI guard listing the real dist tree.
