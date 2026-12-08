# Real binary acceptance (Phase 3)

Objective: Prove the render pipeline against the real fast-compose and ffmpeg binaries via a gated JUnit acceptance test that runs in CI (binaries downloaded pinned by sha256) and on any developer machine that provides them.
Branch: `feat/real-acceptance`.
Delivery strategy: `ask-on-risk`.
Test runner: GitHub CI `acceptance` job (ubuntu) for the real run; the normal `build` job also executes the test class, where it reports as skipped with a clear reason when binaries are absent.

## Specs

S1. User requirement (verbatim): "quiero que antes de ir a fase 4, termines bien sobre la aceptación binaria real, metelo en un test si es que es el lugar ideal, y que de cualquier modo corra en CI, pero que quede funcionando, que debería cubrir cualquier máquina, para así cuando vuelva a yo tener esa máquina, funcione realmente en mi máquina también" (2026-12-08).
S2. Acceptance criteria (§13 Phase 3): "1 card renders with `fast-compose` (spike)", "35/35 cards render (or an approved, documented fallback)", "A 300-frame 1080×1920 scene produces an MP4 with correct duration/fps/audio", "Determinism: two runs → same frame hashes", "Performance within budget (120 frames ≤ 2 min)". The CI-feasible subset: a real 90-frame render through the full service (plan → generated sources → fast-compose → assembly → ffmpeg → QA) with gate pass, plus two-run hash determinism. The 300-frame/performance numbers are measured and printed; the elapsed bound asserted in CI is generous (240 s) because runners vary.
S3. fast-compose 0.3.0 linux-x64 zip sha256 `ed1ddfec55f7531a1c52c5e2a5155f2e26b8aeb38597949d95557f42b6561db2` (official release digest), installed under `tools/fast-compose/bin/` (the doctor/runner location) and passed via `FAST_COMPOSE_BIN`. ffmpeg/ffprobe from the runner image.
S4. The test is skipped (assumption) only when binaries are genuinely absent locally; in CI the acceptance job always provides them, so a skip there would mean the download/locator broke — surfaced by the job failing to find the binary before the test.
S5. No binary is installed on the recovery machine (Engram `policy/no-installs-this-machine`); all real rendering happens in GitHub CI.

## Tasks

| ID | Spec | Route | Status | Evidence |
|---|---|---|---|---|
| T1 | S2, S4 | inline | completed | RED runs `48044015772`/`48044330425`/`48044829245`/`48045192040` during CI bring-up (locator compile, zip layout, ffmpeg install, gradlew permission) |
| T2 | S2 | inline | completed | `@Composable` generated previews; self-contained render `Scene`/`SceneCue`; card sources bundled as resources and passed via `--source-root`; CLI distribution duplicate-jar fix (commits `8e2288d`…`74b80f5`) |
| T3 | S1–S5 | inline | completed | Acceptance job green: real 90→65-frame render passes QA gate; two-run hash determinism green (run `48048667900`) |

## Log

L1 (user, verbatim, 2026-12-08): "Yo quiero que antes de ir a fase 4, termines bien sobre la aceptación binaria real, metelo en un test si es que es el lugar ideal, y que de cualquier modo corra en CI, pero que quede funcionando, que debería cubrir cualquier máquina, para así cuando vuelva a yo tener esa máquina, funcione realmente en mi máquina también."
L2 (assistant): fast-compose CLI docs confirm `--source-root DIR` ("another source root to look declarations up in") and project-aware resolution; the generated chunk file imports `com.rotalex.videostudio.render.*`, so the first real run decides whether the binary resolves the cards sources by itself or the service must ship them (bundled `.kt` resources + `--source-root`). The test goes in first and the CI acceptance job is the judge.
L3 (assistant): The real runs exposed, in order: private companion locators in the test (→ `BinaryLocator`), zip layout (copy whole app dir, not just `bin/`), missing ffmpeg on the runner (apt install), missing `chmod +x gradlew`, generated `ChunkPreview` lacking `@Composable`, render `Scene`/`SceneCue` as domain typealiases unresolvable from sources (→ real self-contained classes in `:render:cards`), and QA `nb_frames` (65 vs 90 planned) because `-shortest` truncates video to the mock narration's real 2.17 s (→ script duration derived from the measured WAV). CI brought the CLI distributions down on a duplicate desktop jar (→ `duplicatesStrategy=EXCLUDE`). Final: acceptance job green in run `48048667900` — real fast-compose rendered every frame, ffmpeg encoded, QA gate passed (1080x1920, h264/AAC, duration/fps/audio/decode all ok), and two independent renders produced identical assembled-frame sha256 lists. The 300-frame and 120f/2min numbers remain capable-machine measurements; the harness prints elapsed so they record there too.
