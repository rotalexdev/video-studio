# Parity: ab_hooks (T26) — Phase 6 tool port

Objective: port legacy `scripts/ab_hooks.py` (A/B hook experiments: validated variant hooks from other matrix scripts) to Kotlin behind `video-studio script ab [--legacy <payload>] [--words <file>] [--escribir <slug>:<n>] [--destino <dir>] [--gate] [--json]`.
Branch: `feat/parity-abhooks`.
Test runner: Gradle + CI only.

## Specs

S1. **Candidates:** per script, up to 2 validated variants — same-account hooks first (slug order, excluding self), then cross-account hooks flagged `crossVoice` (own pool first, account+slug order), deduplicated by exact text. Deterministic.
S2. **Checks:** every candidate passes the shared word filter (T13, blocking severity only, per-account whitelist honored) and the target bible (T14: forbidden phrases and avoided vocab as normalized substrings, word limit from `max_palabras` with 18 fallback) before being proposed. Cross-voice variants emit AVISO `AB1-cruza-voz`; scripts with no valid pool emit AVISO `AB2-sin-pool`. No FAILs: the gate always passes.
S3. **Write:** `--escribir <slug>:<n>` writes the variant script (legacy YAML shape, first beat voice replaced, `ab` experiment block declared) to `<destino>/<slug>/guion-<stem>-ab<n>.yaml` — never inside `guiones/`. Invalid spec or missing variant exits 5 (legacy exits 1 by printing the error; noted deviation consistent with the other Kotlin commands).
S4. No regressions: full build matrix, parity and acceptance stay green.

## Tasks

| ID | Specs | Route | Status | Evidence |
|---|---|---|---|---|
| T1 | S1–S2 | inline | done | `AbHookPlanner` + domain models + unit tests (checks incl. whitelist/fallback, candidate ordering, dedup, AB1/AB2, counts) |
| T2 | S3 | inline | done | `script ab` command wired in `Main.kt` + manual inventory entry |
| T3 | S4 | inline | pending | CI green on PR; merge on green; main CI verified |

## Log

L1 (assistant): Fourteenth Phase 6 parity unit (PRE-RENDER-adjacent experiment tooling). Also closes `parity-router.md` T3 once its main CI is confirmed green.
