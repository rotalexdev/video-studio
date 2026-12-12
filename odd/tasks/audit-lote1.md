# Audit lote 1 (2026-12-12, base commit 2d2f00b): cheapest external findings

Objective: close four small independent audit findings, one commit/PR per item, applying each only where evidence supports it. No opportunistic refactors, no new dependencies, no version-catalog or vendored-engine changes.
Branch per item: `fix/zip-limits`, then docs/version and spike branches in order.
Test runner: Gradle in GitHub Actions only (no local builds on this machine).

## Specs

S1. **Zip limits:** the four unbounded zip readers get the FileAccountStore pattern \u2014 named MAX_ZIP_ENTRIES / MAX_ZIP_ENTRY_BYTES / MAX_ZIP_TOTAL_BYTES constants, streaming counted copies, clear errors past the cap, no file-format change. Readers: `WebAppDelivery.extract`, `SnapshotManager` verify/restore, `SkillsSync.zipTree`, `JobRunners.extract`. Caps are tuned per reader with generous headroom over legitimate payloads (real webApp bundle: 10 entries, ~29 MiB total).
S2. **Docs/version drift:** README phase/modules table, PLAN stale header, and a single version source (`gradle.properties` `appVersion`; module defaults removed).
S3. **KMP scope declared:** README states the real multiplatform scope (no iOS/native targets), no new targets.
S4. **Spike out of default build:** `spike/cmp-render` excluded from settings by default (opt-in property), documented how to run; CI green without it.

## Tasks

| ID | Specs | Route | Status | Evidence |
|---|---|---|---|---|
| T1 | S1 | inline | done | PR #126 squash `52662f2`; caps + rejection tests per reader; PR CI green (x64/Windows/arm64/acceptance/parity) |
| T2 | S2 | inline | done | PR #127 squash `66437d8`: gradle.properties single source (0.4.0-SNAPSHOT after v0.3.0), module literal defaults removed, AppVersion fallback `unknown`, README phase/modules, PLAN historical header |
| T3 | S3 | inline | done | PR #128 squash `3e8ebcc`: README declares the real KMP scope (6 modules, JVM/Android/JS/Wasm subsets, no iOS/native) with per-module targets verified in each build file |
| T4 | S4 | inline | done | this PR: settings includes :spike:cmp-render only with -PincludeSpike; arm64 workflow drops spike tasks; spike/README documents opt-in runs |

## Log

L1 (assistant): Evidence collected before edits. Item 1 confirmed: all four readers read unbounded (`zip.readBytes()` / `input.readBytes()`), FileAccountStore caps at `MAX_ZIP_ENTRIES=256`, 5 MiB entry, 20 MiB total. Precision vs audit: in SkillsSync the cited line 185 is bundle()'s CRC re-read of its OWN just-written zip; the external-input reader in that file is `zipTree` (consumes downloaded zips), so the cap lands there.
L2 (assistant): Item 2 confirmed: README says Phase 1 scaffold while Status lists phases 0\u20136 done; modules table lists 5 of 15; PLAN header says specification proposal/no production code/no commits at ~50k Kotlin LOC (50,132 measured); `gradle.properties` carries `appVersion=0.1.0-SNAPSHOT` while cli/androidApp build defaults and AppVersion fallback say `0.3.0-SNAPSHOT` (README line 33 repeats 0.3.0).
L3 (assistant): Item 3 confirmed: 6 product modules use the multiplatform plugin (core:domain, render:cards, studio:web, shared, webApp, remote) with jvm/android/js/wasmJs subsets; no iOS or native targets anywhere. Spike would be a 7th.
L4 (assistant): Item 4 confirmed: `include(":spike:cmp-render")` unconditional in settings.gradle.kts; the arm64 CI leg invokes spike tasks explicitly and must be adjusted with the exclusion. Nothing else depends on the spike module.

L5 (assistant): Item 1 merged as PR #126 (`52662f2`). v0.3.0 release (cut from `858c43f`) verified against the published assets: 8 checksum lines, jar/deb/rpm sha256 OK, `video-studio 0.3.0` runs, deb metadata sane. Item 2: the bump lifecycle in earlier PRs edited module defaults instead of `gradle.properties`, which is how the drift formed; restoring the original S4 design (studio-versioning.md) makes gradle.properties the only literal.

L6 (assistant): Item 2 merged as PR #127 (`66437d8`); its CI build proved the property resolves from gradle.properties with the module defaults removed. Item 3 targets verified per build file: core:domain jvm+wasmJs+js, render:cards jvm+android+wasmJs+js, studio:web js, shared jvm+wasmJs+js+android, webApp js+wasmJs, remote jvm+wasmJs; no ios/linux/macos/mingw target anywhere.

L7 (assistant): Item 3 merged as PR #128 (`3e8ebcc`). Item 4: only references to the spike module were settings.gradle.kts and the arm64 workflow's explicit task list (both adjusted); no product module depends on it. CI on this PR proves the default build is green without the spike.

L8 (assistant): First PR CI run found what the initial grep missed: the acceptance job runs :spike:cmp-render:jvmTest (GeneratedChunkRenderTest) against the real fast-compose binary. Instead of deleting that proof, the acceptance step now opts in explicitly with -PincludeSpike=true; the default build (./gradlew build) stays spike-free.
