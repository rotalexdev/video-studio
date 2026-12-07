# Model installer (Phase 2)

Objective: Add `ModelInstaller` wrapping `audiocpp_model_manager install`, with optional per-file SHA-256 verification, exposed as `audio install`.
Branch: `feat/model-installer`.
Delivery strategy: `ask-on-risk`.
Test runner: Gradle `test` (JUnit 5 + `kotlin.test`) via GitHub CI only; no toolchain is installed or run on the recovery machine.

## Specs

S1. "`ModelInstaller`: `audiocpp_model_manager install <id>`; verifies sha256; caches in `models/`." The manager contract (upstream README this session): `audiocpp_model_manager install <package-id> --models-root <models>`. The installer runs exactly that argv through the injectable `CommandRunner`, with a long default timeout (1800 s) because installs download.
S2. Binary resolution: `AUDIOCPP_MODEL_MANAGER` env when set, else PATH lookup for `audiocpp_model_manager`. A missing binary fails before anything runs; a non-zero manager exit fails with its stderr detail. Nothing is downloaded by tests: a stub runner writes the installed files.
S3. Verification: when a spec is supplied (`{"files":[{"path":"<relative>","sha256":"<hex>"}]}`), every listed file must exist under the models root and match its SHA-256, otherwise the install fails naming the file. Without a spec, the outcome reports the discovered files under the root with zero verified — no integrity claim is invented.
S4. CLI: `audio install <package-id> --models-root <dir> [--spec <file.json>] [--json]`. Missing manager binary or malformed spec exits `5`; manager or verification failures exit `1`. Success prints the package, root, and verified/discovered file counts.
S5. No build runs on the recovery machine (see Engram `policy/no-installs-this-machine`); verification is GitHub CI `gradlew build` on Ubuntu and Windows with a stub runner — no model is downloaded. Continuation is standing instruction: "Hazlo, seguí y no pares a menos que sea necesario" (2026-12-07).

## Tasks

| ID | Spec | Route | Status | Evidence |
|---|---|---|---|---|
| T1 | S1–S3 | inline | pending | `ModelInstaller` in `core/engine` + domain spec/outcome |
| T2 | S4 | inline | pending | `audio install` CLI + README |
| T3 | S1–S5 | inline | pending | Stub-runner tests (argv, verify, mismatch, missing, failure); CI green; merge on green |

## Log

L1 (user, verbatim, 2026-12-07): "Sigue" — continue Phase 2 under the standing instruction "Hazlo, seguí y no pares a menos que sea necesario".
L2 (assistant): Contract from the upstream README fetched last unit: native builds provide `audiocpp_model_manager` with `list` and `install <package-id> --models-root <models>` (same downloader as the WebUI). PLAN §12.2 requires the installer to verify sha256 and cache under `models/`; verification here is spec-driven (the caller supplies expected file hashes), because the manager's own package metadata format is upstream-internal and adopting it blind would invent a schema.
