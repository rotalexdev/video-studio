# CMP migration spike: one card rendered via fast-compose library on JVM + wasmJs

Objective: prove (or refute) that the JS visual stack can move to Compose Multiplatform before retiring any vendored engine — render one real card scene (`impact-open`) through the `fast-compose` KMP library (`io.github.fast-compose:fast-compose:0.3.0`, the version the render binary already pins) on JVM and wasmJs, and compare against the binary render. Decision recorded in PLAN §1/§18/§14.1 (2026-12-08).
Branch: `feat/cmp-render-spike` (spike; throwaway-friendly, may close without merging if the verdict is negative).
Test runner: Gradle + CI only; no toolchain is installed or run on the recovery machine.

## Specs

S1. **JVM library render.** A spike module (or test) feeds the generated `impact-open` scene source (the same source `FramesGenerator` hands the fast-compose binary via `--source-root`) to `rememberComposeCode`/`FastComposePreview` with the `0.3.0` library and captures a rendered frame (image) in CI. The frame is compared with the binary render of the same scene within the project's visual tolerance; the comparison result is recorded as evidence either way.

S2. **wasmJs compile.** A minimal `webApp` wasmJs target compiles and bundles in CI with the same library dependency and a `FastComposePreview` host page. It does not need to pass visual tests in this spike — compiling and linking the interpreter for wasmJs is the claim under test. (js target is the known-good baseline and is not part of the spike.)

S3. **API surface audit.** Every Compose API the 35 cards and the frame/chunk generators use is checked against the library's supported bindings (foundation/Material3/icons/resources/network images per its LIBRARY.md). Unsupported APIs are listed with the card(s) affected; a card blocked by an unsupported API is evidence against the interpreter path for that card (compiled shared composables remain the fallback).

S4. **Verdict doc.** `odd/tasks/cmp-render-spike.md` Log gets a verdict: proceed to `shared` extraction + per-engine migration, pivot to compiled-composables-only, or stop. No engine file is deleted and no production preview path changes in this spike.

S5. No regressions: existing CI jobs stay green; the spike module is additive only.

## Tasks

| ID | Specs | Route | Status | Evidence |
|---|---|---|---|---|
| T1 | S3 | inline | pending | API-surface audit table (card APIs vs library bindings) |
| T2 | S1 | inline | pending | JVM library render + image comparison vs binary render |
| T3 | S2 | inline | pending | wasmJs target compiles/bundles in CI |
| T4 | S4–S5 | inline | pending | Verdict recorded; keep or discard spike code per verdict |

## Log

L1 (user): "migrar lo que tienen esos codigos web, js, etc a cmp" — user directed migrating the web/JS visual code to CMP, noting fast-compose ships a CMP library with web/wasm support (org `fast-compose/` on GitHub).

L2 (assistant): Verified against the org: 8 repos; main repo topics include `compose-multiplatform`; one Maven Central artifact `io.github.fast-compose:fast-compose` for Android/iOS/JVM/JS/Wasm; latest release `v0.3.0` (2026-11-16) matches the binary version pinned in our CI acceptance job (sha256 `ed1ddfec…`); API `rememberComposeCode(initialSource)` + `FastComposePreview(code, modifier)` renders Compose source at runtime with foundation/Material3/icons/resources/network-image bindings. Decision recorded in PLAN §1/§14.1/§18 same day. Spike-first per the §7 precedent.
