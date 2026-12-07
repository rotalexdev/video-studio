# Theme tokens (Phase 3)

Objective: Port the per-account M3 color packs (`color-pack/<account>/tokens.json`) into canonical Kotlin theme tokens with validation and WCAG contrast helpers.
Branch: `feat/theme-tokens`.
Delivery strategy: `ask-on-risk`.
Test runner: Gradle `test` (JUnit 5 + `kotlin.test`) via GitHub CI only; no toolchain is installed or run on the recovery machine.

## Specs

S1. "`render/theme`: `m3kit` port (72 roles, `mcu`); per-account tokens from `color-pack/tokens.json`." Each pack carries `meta` (account, seed, variant, contrastLevel), light and dark schemes of the 36 Material 3 roles (72 total), and a `refPalette` of tonal keys. The three legacy packs are bundled byte-identical as engine resources (`estoico_diario` seed `#4A635D` neutral, `mentalidad_feroz` `#C62828` vibrant, `riqueza_mental` `#8C6D1F` fidelity).
S2. Loader: parse a token file from text, path, or bundled account id (unknown account is a configuration error naming the available accounts). Unknown meta fields are ignored; scheme maps preserve the source values verbatim.
S3. Validation: the canonical 36-role list per scheme; `missingRoles` reports absent roles in canonical order, and `color(role, dark)` resolves a scheme color or `null`. Contrast helpers implement WCAG relative luminance over `#RRGGBB` values: `contrastRatio` (21.0 for black/white), with malformed hex rejected as `IllegalArgumentException`.
S4. CLI: `render theme <account> [--dark] [--json]` prints the scheme roles (or the full tokens JSON) for a bundled account; unknown account exits `5`. Generating new palettes from a seed (the MCU tonal engine in m3kit.js) is out of scope for this unit: packs are loaded, validated, and measured, not regenerated.
S5. No build runs on the recovery machine (see Engram `policy/no-installs-this-machine`); verification is GitHub CI `gradlew build` on Ubuntu and Windows. Continuation is standing instruction: "Hazlo, seguí y no pares a menos que sea necesario" (2026-12-07).

## Tasks

| ID | Spec | Route | Status | Evidence |
|---|---|---|---|---|
| T1 | S1–S3 | inline | pending | Domain `ThemeTokens` + loader + contrast helpers |
| T2 | S4 | inline | pending | `render theme` CLI + README |
| T3 | S1–S5 | inline | pending | Bundled-pack/missing-role/contrast tests; CI green; merge on green |

## Log

L1 (user, verbatim, 2026-12-07): "sigue" — continue Phase 3 under the standing instruction "Hazlo, seguí y no pares a menos que sea necesario".
L2 (assistant): Inspected the recovered packs: each `tokens.json` has `meta` + `light`/`dark` with exactly 36 roles (primary…surface-container-highest) plus a 6-key × 13-tone `refPalette`, generated deterministically by mcu 0.3.0. The three packs (24 KB total) ship byte-identical as engine resources. Regenerating palettes from seeds (the m3kit.js MCU engine) is deliberately out of scope: this unit loads, validates, and measures the authoritative packs.
