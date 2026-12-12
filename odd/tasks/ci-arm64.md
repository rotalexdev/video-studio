# Phase 7: CI on Linux arm64

Objective: add `.github/workflows/ci-arm64.yml` running the full build on native `ubuntu-24.04-arm` runners (PLAN §20.1 matrix leg), mirroring the proven ubuntu build job (JDK 21, Node 22, Android SDK 37 ensure-step, wrapper chmod, next-version script test, full build, web distribution verification).
Branch: `feat/ci-arm64`.
Test runner: the arm64 workflow itself.

## Specs

S1. Runs on push and pull_request on `ubuntu-24.04-arm` with a 45-minute timeout.
S2. Same toolchain setup as the x64 ubuntu job; the Android SDK step tolerates sdkmanager unavailability exactly like `ci.yml` (AGP auto-download fallback already proven).
S3. No regressions: existing x64/Windows/parity/acceptance jobs unchanged.

## Tasks

| ID | Specs | Route | Status | Evidence |
|---|---|---|---|---|
| T1 | S1–S3 | inline | done | `ci-arm64.yml` workflow added |
| T2 | S1 | inline | done | arm64 run green on PR #119 (48977551480) and on main since |

## Log

L1 (assistant): Phase 7 unit after packaging. The doctor-on-three-platforms acceptance is exercised by this leg (full build includes doctor tests) once green.
L2 (assistant): Arm64 bring-up findings: (1) the newest cmdline-tools delegates sdkmanager to a native x86_64-only `android` binary — pinned `9477386` (pure shell+Java) plus `chmod +x bin/*` (zip extraction drops exec bits on this runner) and a written `local.properties`; (2) AGP's bundled aapt2 is x86_64-only, so the leg builds JVM/JS/Wasm modules and Android Kotlin compilation without resource processing; (3) `desktopApp` tests needed the `skiko-awt-runtime-linux-arm64` test runtime (added).
