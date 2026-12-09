# CMP migration spike: one card rendered via fast-compose library on JVM + wasmJs

Objective: prove (or refute) that the JS visual stack can move to Compose Multiplatform before retiring any vendored engine — render one real card scene (`impact-open`) through the `fast-compose` KMP library (`io.github.fast-compose:fast-compose:0.3.0`, the version the render binary already pins) on JVM and wasmJs, and compare against the binary render. Decision recorded in PLAN §1/§18/§14.1 (2026-12-08).
Branch: `feat/cmp-render-spike` (spike; code preserved on the branch, verdict merged to main).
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
| T1 | S3 | inline | completed | Cards import only foundation (Canvas/layout/shapes/border), material3 (Text/MaterialTheme/ColorScheme/Typography) and ui graphics/text/unit — all inside the library foundation/material3 binding families; no icons/resources/Coil/animation usage in cards |
| T2 | S1 | inline | completed | Handcrafted scene green first (run `48208060947`); then real generated chunk: library render matches binary render within mean-abs-diff ≤ 16 in acceptance (run `48214458886`) |
| T3 | S2 | inline | completed | wasmJs target compiles/links in the normal CI build (Ubuntu+Windows) — run `48208060947` |
| T4 | S4–S5 | inline | completed | Verdict below; exploratory module discarded from main, code preserved on branch `feat/cmp-render-spike` |

## Log

L1 (user): "migrar lo que tienen esos codigos web, js, etc a cmp" — user directed migrating the web/JS visual code to CMP, noting fast-compose ships a CMP library with web/wasm support (org `fast-compose/` on GitHub).

L2 (assistant): Verified against the org: 8 repos; main repo topics include `compose-multiplatform`; one Maven Central artifact `io.github.fast-compose:fast-compose` for Android/iOS/JVM/JS/Wasm; latest release `v0.3.0` (2026-11-16) matches the binary version pinned in our CI acceptance job (sha256 `ed1ddfec…`); API `rememberComposeCode(initialSource)` + `FastComposePreview(code, modifier)` renders Compose source at runtime with foundation/Material3/icons/resources/network-image bindings. Decision recorded in PLAN §1/§14.1/§18 same day. Spike-first per the §7 precedent.

L3 (assistant): Evidence run `48208060947` — Ubuntu, Windows and acceptance all green with the spike module in the build: version test passed, JVM interpreter render passed (program parsed, diagnostics empty, PNG captured), wasmJs compiled and linked. Two setup findings encoded in the spike branch: the fast-compose 0.3.0 library resolves Compose 1.11.1 (Skiko natives 0.144.6 needed for headless JVM rendering), and the local version catalog (`libs`) is distinct from the external `rootLibs` catalog.

L4 (assistant) VERDICT — PROCEED, with the compiled-composables path as the editor default: the interpreter preview is proven on JVM and compiles for wasmJs, so generated-scene previews via `FastComposePreview`/`FastComposeContent` are viable on web. First shared-module task remains rendering a real generated chunk (FramesGenerator output) through the library and comparing pixels against the binary render before any engine is retired. The exploratory `:spike:cmp-render` module is removed from main by this docs change; its code stays reachable on branch `feat/cmp-render-spike` per the no-delete-branches rule.

L5 (assistant): Real-chunk proof landed on branch `feat/shared-scene-render`: a `FramesGenerator` chunk (mid-beat frame) rendered through the library via a `SourceProvider` over the real `render:cards` sources, using the host API (`Interpreter.previews` + `Render`) at 270x480dp/density 4 with the preview background honored. The acceptance job now also runs this comparison against the actual fast-compose binary: mean abs pixel diff ≤ 16 (run `48214458886`, all jobs green). Two findings encoded in the test: capture must poll until pixels are drawn (the interpreter needs frames after parsing), and the preview `@Preview(showBackground)` background is the host's job when bypassing `FastComposePreview`. The `:spike:cmp-render` module stays in main as the regression harness for library rendering; the `shared` extraction (state/API client/UI) is the next unit.
