# Studio versioning: own next-version script + single version source (Phase 7 pulled forward)

Objective: automatize the release number without third-party actions — a repo-owned script computes the next SemVer from Conventional Commits since the last `v*` tag on `main`, a manual-dispatch release workflow applies it (tag + GitHub Release), and the CLI version gets a single Gradle-fed source instead of duplicated `"0.1.0"` literals. Recorded in PLAN §18 Phase 7.
Branch: `feat/studio-versioning`.
Test runner: Gradle + CI only; no toolchain is installed or run on the recovery machine.

## Specs

S1. Version decision recorded in PLAN §18 Phase 7: own script chosen over `github-tag-action` (third-party with write access) and `release-please` (permanent release PR machinery); tag on `main` is the source of truth; `dev → main` promotion (when `dev` exists) also squashes.

S2. `scripts/next-version.sh [base-tag] [head-ref]` prints exactly `<version> <bump>`: bump from Conventional Commits in `<base>..<head>` (default base = newest merged `v*.*.*` tag, default head = `HEAD`; no tag → from the root commit over base `0.0.0`). `feat:` → minor, `fix:`/`perf:` → patch, breaking (`!:` or `BREAKING CHANGE:`/`BREAKING-CHANGE:` footer) → major — with the pre-1.0 policy: while major is 0, breaking and `feat:` both bump minor. `docs:`/`chore:`/`test:`/`refactor:` alone → exit non-zero ("no releasable commits"). Merge commits never bump.

S3. `scripts/next-version-test.sh` proves S2 against throwaway git repositories (feat/fix/breaking on 0.x and ≥1.x, footer breaking, docs-only rejection, no-tag bootstrap). CI runs it on Ubuntu and Windows (bash) before the Gradle build.

S4. Single version source in the CLI: Gradle property `appVersion` (default `0.1.0-SNAPSHOT`, settable with `-PappVersion=<v>`) is expanded into the `version.txt` classpath resource; `AppVersion.VERSION` reads it and is consumed by both `VersionCommand` and `DoctorReport` (the duplicated `"0.1.0"` literals are gone). `RenderQaReport.version` in `core/domain` is a report-format version and stays untouched.

S5. `.github/workflows/release.yml`: manual `workflow_dispatch` with `dry_run` (default `true`). It computes the next version with the script, builds with `-PappVersion=<computed>`, and only when `dry_run=false` creates annotated tag `v<version>` and a GitHub Release with generated notes. Permissions: `contents: write` on that job only.

S6. No regressions: health, projects, jobs, accounts, theme, audio, assets/i18n, engines, and the acceptance job stay green.

## Tasks

| ID | Specs | Route | Status | Evidence |
|---|---|---|---|---|
| T1 | S2–S4 | inline | completed | RED run `48165221193`: next-version step fails with missing script (exit 127) |
| T2 | S2–S4 | inline | completed | `scripts/next-version.sh` (7/7 local cases green), `version.txt`/`AppVersion`, literals removed (commits `170cf33`, `7bbd577`) |
| T3 | S1–S6 | inline | completed | CI green `48166186367` (Ubuntu+Windows+acceptance); `release.yml`; PLAN Phase 7; README |

## Log

L1 (user): "Si, hazlo, y ve por el script propio" — register the versioning decision in Phase 7 (like the queue/security decisions) and implement the own-script option rather than a third-party action.

L2 (assistant): Pre-1.0 policy keeps breaking changes on minor bumps while major is 0; the script encodes that so the policy is executable, not prose. Squash PR titles are already Conventional Commits, which is the script's input.

L3 (assistant): GREEN `48166186367` after one fix: `filesMatching`+`expand` closures are incompatible with the enabled configuration cache, so the resource filter became an Ant `ReplaceTokens` filter at task level (safe: `:cli` ships only `version.txt` as a resource). The release workflow is `workflow_dispatch` with `dry_run` defaulting to true, so nothing tags automatically.

L4 (assistant, SNAPSHOT lifecycle): we do not stay on `0.1.0-SNAPSHOT` forever. It is the in-progress label for work toward the first release. The release build overrides it with the computed version (`-PappVersion=0.1.0`); right after releasing, the `appVersion` default in `gradle.properties` is bumped by one line to the next target (e.g. `0.2.0-SNAPSHOT`) so local/CI builds announce the upcoming version again. Manual one-line bump chosen for now; deriving the snapshot dynamically from the last tag is a later refinement.
