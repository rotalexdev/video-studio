# FastCompose runner + frame assembler (Phase 3)

Objective: Add the fast-compose chunk runner (binary location, exact render argv, output validation) and the frame assembler (continuous renaming, SHA indexing) behind stub-verified contracts.
Branch: `feat/fastcompose-runner`.
Delivery strategy: `ask-on-risk`.
Test runner: Gradle `test` (JUnit 5 + `kotlin.test`) via GitHub CI only; no toolchain is installed or run on the recovery machine.

## Specs

S1. "Locates the binary: `FAST_COMPOSE_BIN`, `fast-compose` on PATH, or `tools/fast-compose/bin/fast-compose`." Resolution order is exactly that; an explicit env path that does not resolve to an executable is not silently replaced by PATH.
S2. "Command: `fast-compose render <Frames.kt> -o <out> --density 4 --size 270x480 --wait 0 --no-progress --json`." (§13.5) Density and size are configurable; the expected PNG dimensions derive from size × density (1080×1920 at the defaults). Timeout is configurable (default 600 s); failures retry up to a bounded attempt count (default 2 total attempts); every attempt's stdout/stderr is logged to `<out>/fast-compose.log`. A failing card/tool always surfaces its error — never silenced.
S3. "Validates: exit 0, parseable JSON, PNG count == chunk frames, dimensions 1080×1920." (§13.5) Non-zero exit, unreadable JSON, wrong PNG count, invalid PNG headers, or wrong dimensions all fail the render naming the cause.
S4. "Renames to a continuous `%05d.png`; verifies count and per-frame sha256; writes `frames/index.json`; detects duplicate or missing frames; fails with diagnostics." (§13.6) Assembly validates every chunk's PNG count and frame-range uniqueness before writing anything, then copies frames to continuous `%05d.png` names and writes the index (`frame`, `name`, `sha256` per entry).
S5. No build runs on the recovery machine (see Engram `policy/no-installs-this-machine`); verification is GitHub CI `gradlew build` on Ubuntu and Windows with a stub command runner — no fast-compose binary is executed. Continuation is standing instruction: "Hazlo, seguí y no pares a menos que sea necesario" (2026-12-07).

## Tasks

| ID | Task | Route | Status | Evidence |
|---|---|---|---|---|
| T1 | S1–S3 | inline | pending | `FastComposeRunner` + result types |
| T2 | S4 | inline | pending | `FrameAssembler` + `frames/index.json` |
| T3 | S1–S5 | inline | pending | Stub-runner/assembler tests; CI green; merge on green |

## Log

L1 (user, verbatim, 2026-12-07): "sigue" — continue Phase 3 under the standing instruction "Hazlo, seguí y no pares a menos que sea necesario".
L2 (assistant): Scoped from PLAN §13.5–13.6 verbatim. The runner reuses the injectable `CommandRunner` from the audio providers, so the exact argv, retries, log file, and PNG validation are pinned by a stub runner that writes synthetic PNGs — the real binary is neither installed nor executed on this machine. Assembler validation (count, duplicates) runs before any output is written, per §13.6 "fails with diagnostics".
