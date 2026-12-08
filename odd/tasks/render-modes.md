# Render draft/final modes (Phase 3)

Objective: Add `--draft`/`--final` modes to `render video` (§13.11) and make QA expectations follow the requested size × density instead of always assuming 1080×1920.
Branch: `feat/render-modes`.
Delivery strategy: `ask-on-risk`.
Test runner: Gradle `test` (JUnit 5 + `kotlin.test`) via GitHub CI only; no toolchain is installed or run on the recovery machine.

## Specs

S1. "Modes: `--draft` (720×1280, density 3), `--final` (1080×1920, density 4)." (§13.11) Draft renders at size 240x427 with density 3 (720x1281, the closest integer size to 720x1280 at density 3); final renders at size 270x480 with density 4 (1080x1920). An explicit `--density` still wins over the mode default.
S2. QA dimension expectations derive from the request: expected width/height = size × density (the same derivation the fast-compose runner validates for chunk PNGs). A malformed size fails as a configuration error (exit `5` via the existing `IllegalArgumentException` mapping).
S3. `--draft` and `--final` together are invalid usage (exit `2`, §10.3).
S4. No build runs on the recovery machine (see Engram `policy/no-installs-this-machine`); verification is GitHub CI `gradlew build` on Ubuntu and Windows with the scripted stub runner. Standing instruction: "sigue y por favor no pares más a cada rato, sigue trabajando hasta terminar yoda la fase completa, no pares" (2026-12-08).

## Tasks

| ID | Spec | Route | Status | Evidence |
|---|---|---|---|---|
| T1 | S2, S4 | inline | completed | RED run `48030991764` (draft-dims test failed: QA still expected 1080x1920) |
| T2 | S1, S2 | inline | completed | Service derives QA dims from size × density; malformed size rejected (commit `fc57ad0`) |
| T3 | S1, S3 | inline | completed | CLI `--draft`/`--final` flags (exit `2` on conflict) + README (commit `fc57ad0`) |
| T4 | S1–S4 | inline | completed | GREEN run `48031320462` Ubuntu+Windows first try at `fc57ad0` |

## Log

L1 (user, verbatim, 2026-12-08): "Sigue y por favor no pares más a cada rato, sigue trabajando hasta terminar yoda la fase completa, no pares" — keep going until Phase 3 is complete.
L2 (assistant): Explored first: `RenderVideoRequest` already carries `density` and `size`, the runner validates PNG dimensions from them, but `RenderVideoService` called QA with the 1080x1920 defaults — so any non-final render could never pass QA. Fix is deriving expected dims in the service plus CLI mode flags; the stub runner/probe helpers become size-configurable in the test commit.
L3 (assistant): Tests-first commit observed RED in CI run `48030991764` (draft-dims test failed as expected: QA gate false under the hardcoded 1080x1920 expectation). Implementation in `fc57ad0`: service parses `size` (malformed → `IllegalArgumentException`) and passes size × density to QA; CLI adds `--draft` (240x427@3 = 720x1281) / `--final` (270x480@4, default), exit `2` when both are given, explicit `--density` still wins over the mode default. GREEN: CI run `48031320462`, `gradlew build` success on Ubuntu and Windows on the first run. No local build was run per `policy/no-installs-this-machine`.
