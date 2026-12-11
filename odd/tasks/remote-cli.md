# Remote CLI: real colab transport + `remote`/`job` commands (Phase 5)

Objective: make the Colab runner usable for real — a production `ProcessColabCli` invoking the `colab` binary, plus the §10.1 command tree (`remote colab …`, `job …`) driving it, all testable in CI against a stub script.
Branch: `feat/remote-cli`.
Test runner: Gradle + CI only; a shell-script stub named `colab` on a temp PATH exercises the real process transport without any network.

## Specs

S1. **`ProcessColabCli(binary = "colab")`:** runs the binary as a child process (argument lists, never shells): `new` → `colab new -s <session> [flags]`; `upload` → `colab upload -s <session> <zipFile> <remotePath>` (zip bytes written to a temp file); `exec` → `colab exec -s <session> -f <file>` with the bootstrap content written to a temp file; `download` → `colab download -s <session> <remotePath>` to a temp file whose bytes are returned; `readRemoteFile` → `colab exec -s <session> -- cat <path>` stdout (null on non-zero exit); `stop` → `colab stop -s <session>`. A missing binary surfaces as exit 127-style failure through the runner (no raw IOException escapes the transport contract).

S2. **Workspace job records:** the CLI persists each submitted job under `<workspace>/jobs/<id>/` (`job.json` spec record + `bundle.zip` when built) so `job list/show/logs` work across invocations; `job.json` gains the additive `bundleSha256` field (null for local jobs).

S3. **Commands** (exit 6 on remote errors, 5 on config errors):
- `remote colab run --session <s> [--gpu <t>] [--tpu <t>] [--high-mem] [--keep] -- <command…>`: builds the bundle from `--input` files (repeatable, workspace-relative), submits to `ColabJobRunner`, streams monitor events, downloads artifacts into `jobs/<id>/`, prints the final state; `--json` emits one JSON object.
- `remote colab new|exec|upload|download|stop|status|usage` map 1:1 to the corresponding `colab` binary invocations (status/usage pass through; unknown sessions surface the binary's error).
- `job list` (ids + states from records), `job show <id>` (record JSON), `job logs <id>` (recorded log lines, from `job.log` when present), `job cancel <id>` (marks the record cancelled; live attach lands with the server routing unit).

S4. **Stub proof in CI:** a JVM test writes a tiny `colab` stub script (records argv to a file, emits a heartbeat on `cat`), prepends it to PATH via the transport's binary path, and drives `ProcessColabCli` through new/upload/exec/cat/stop asserting both argv and outputs. Stdout/stderr of the child are never inherited into the test JVM's own output.

S5. No regressions: `:remote` contract tests, build matrix, parity and acceptance stay green.

## Tasks

| ID | Specs | Route | Status | Evidence |
|---|---|---|---|---|
| T1 | S1, S4 | inline | completed | RED runs `48757294172`/`48758530405`: unresolved transport/records; Clikt delegate API alignment |
| T2 | S1–S3 | inline | completed | `ProcessColabCli`, `RemoteJobRecords`, `RemoteCommands` + wiring (commits `9c976c2`..`b319d1a`) |
| T3 | S4–S5 | inline | completed | CI green `48768149816` (Ubuntu+Windows+parity+acceptance); PR; merge on green |

## Log

L1 (assistant): §15.2/§10.1 shapes the surface. The stub-script test exercises the real process transport (argument lists, exit codes, temp files) without network or a real `colab` binary, keeping §15.5's manual real-session check as the only non-CI step.

L2 (assistant): GREEN `48768149816`. Iteration notes: Clikt 5.2 variadic delegates need the arguments-package `multiple()` import and typed `List<String>` properties (the options `multiple` does not apply to arguments); the Windows stub initially wrote the download payload to the wrong positional argument. The stub-script test drives the real process transport (argv recording, heartbeat cat, download bytes, missing-binary 127) on both OSes.
