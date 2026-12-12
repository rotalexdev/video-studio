# Phase 7 packaging: fat jar + jpackage app images in the release

Objective: publish portable distribution assets with every release — the all-in-one fat jar and native app images (Linux tarball, Windows zip) — verified through the release workflow dry-run before the v0.2.0 cut.
Branch: `feat/packaging`.
Test runner: Gradle + CI only (packaging tasks run in the release workflow; a dry-run dispatch is the verification).

## Specs

S1. **Fat jar:** `:cli:fatJar` merges the runtime classpath into one executable archive (Main-Class manifest, signature/module metadata excluded, EXCLUDE duplicates strategy like the distributions).
S2. **App image:** `:cli:jpackageImage` runs `jpackage --type app-image` over the fat jar into `cli/build/jpackage/video-studio` with the computed `appVersion` (plain SemVer on releases).
S3. **Release assets:** the Linux release job additionally publishes `video-studio-<v>-all.jar` and `video-studio-<v>-linux-x64.tar.gz`; a Windows job (always building, uploading only on real releases) publishes the fat jar and `video-studio-<v>-windows-x64.zip` and merges its sha256 lines into the published `checksums.txt`.
S4. No regressions: full build matrix, parity and acceptance stay green; the v0.1.0 asset set (webapp zip + checksums) is preserved.
S5. **Installers:** `:cli:jpackageDeb`, `:cli:jpackageRpm`, `:cli:jpackageMsi`, `:cli:jpackageExe` produce native installers (Linux needs `fakeroot`+`rpmbuild`, Windows needs WiX 3.14) published as `video-studio-<v>-linux-x64.{deb,rpm}` and `video-studio-<v>-windows-x64.{msi,exe}` with checksum lines merged like the app images.

## Tasks

| ID | Specs | Route | Status | Evidence |
|---|---|---|---|---|
| T1 | S1–S2 | inline | done | `fatJar` + `jpackageImage` tasks in `cli/build.gradle.kts` |
| T2 | S3 | inline | done | `release.yml` Linux assets + Windows job with checksum merge |
| T3 | S4 | inline | done | PR #118 squash `94b6292`; release dry-run 48971791901 green (both OSes); main CI 48972487094 success |
| T4 | S5 | inline | pending | `jpackageDeb`/`jpackageRpm`/`jpackageMsi`/`jpackageExe` tasks; release dry-run green on both OSes proves installer tooling |

## Log

L1 (assistant): First Phase 7 unit. `.deb/.rpm/.msi` installer types are deferred: app-image archives plus the fat jar are the documented fallback (PLAN §20.1 native-launcher pending note) until installer tooling is proven on the runners.

L2 (assistant): Installer unit (branch `feat/packaging-installers`). The release workflow also smoke-tests the fat jar (`version` output must equal the computed version) on both OSes before publishing. Verification is a dry-run dispatch on the branch; a real cut follows after merge.
