# Legacy account import

Objective: Import the legacy `fabrica-guiones` account payload (`cuentas.yml`, `biblias/*.yml`, `series/*.yml`) into the canonical English account store, without mutating the legacy files.
Branch: `feat/legacy-import`.
Delivery strategy: `ask-on-risk`.
Test runner: Gradle `test` (JUnit 5 + `kotlin.test`).

## Specs

S1. `account import --legacy <path> [--force]` reads a legacy payload directory containing `cuentas.yml`, `biblias/`, and `series/`, maps every account to `accounts/<id>/`, and validates the result before writing. The legacy files are read-only and are never modified. `--force` overwrites an existing account id; without it, an existing id is an error.
S2. Account mapping: `id`, `seed`, `variant`, `voz` -> `voice`, `personalidad` -> `personality`, `receta.nombre` -> `recipe.name`, `receta.tema` -> `recipe.theme`, `receta.retiming` -> `recipe.retiming`, `receta.apilar[]` -> `recipe.stacking[]` with `en` -> `target`, `banda` -> `band` (`estilo` -> `style`), and `publicacion_por_cuenta` -> `publication` (`horario` -> `schedule`, `tono_caption` -> `caption_tone`, `hashtags` -> `hashtags`).
S3. Bible mapping: `cuenta` -> `account`, `nombre` -> `name`, `tono` -> `tone`, `tratamiento` -> `treatment`, `max_palabras` -> `max_words`, `promedio_max` -> `average_max`, `vocab_preferido` -> `preferred_vocab`, `vocab_evitado` -> `avoided_vocab`, `frases_prohibidas` -> `forbidden_phrases`, `cta_patrones` -> `cta_patterns`, `datos_con_numero` -> `numbers_require_data`, `exigir_origen_numeros` -> `require_number_source`, `notas` -> `notes`.
S4. Series mapping: `cuenta` -> `account`, `nombre` -> `name`, `premisa` -> `premise`, `episodios[]` -> `episodes[]` with `n` -> `id`, `tema` -> `title`, `angulo` -> `angle`, `guion_slug` -> `script_path` as `guiones/<slug>.yaml`, and `estilo_sugerido` -> `suggested_style`.
S5. The importer validates every account before writing. A missing `cuentas.yml`, a missing bible, or malformed YAML fails with a clear error and writes nothing. `bio_por_cuenta` is not part of the canonical account yet; the importer reports it as a warning instead of dropping it silently.
S6. Tests use the real legacy 3-account payload copied under test resources and assert every mapped field, the `--force` behavior, and the no-write-on-invalid-input behavior. `gradlew build` passes.

## Tasks

| ID | Spec | Route | Status | Evidence |
|---|---|---|---|---|
| T1 | S2-S4 | inline | completed | Canonical fields added: `personality`, `angle`, `suggested_style`, `forbidden_phrases`, `cta_patterns`, `numbers_require_data`, `require_number_source` |
| T2 | S1-S4 | inline | completed | `LegacyAccountReader` and legacy DTOs in `core/accounts/.../legacy/`; maps all three accounts |
| T3 | S1 | inline | completed | `AccountStore.importLegacy` and `FileAccountStore.importLegacy`; validates before writing |
| T4 | S1 | inline | completed | `account import --legacy <path> [--force]` in `AccountImportCommand`; zip import still works |
| T5 | S5-S6 | inline | completed | Fixtures under `core/accounts/src/test/resources/legacy/`; `LegacyAccountImportTest`; `gradlew build` passes |

## Log

L1 (user, verbatim): "bueno, puedes seguir y empezar ahora"

L2 (assistant): Selected the Phase 1 legacy import as the first bounded unit because it closes the deferred S4 from the scaffold and maps the Spanish legacy payload to the canonical English schema. Scope is `cuentas.yml`, `biblias/*.yml`, and `series/*.yml`; `bio_por_cuenta` is deferred with a warning. Branch `feat/legacy-import`; the PR follows the implementation.

L3 (assistant): The legacy account ids use underscores (`mentalidad_feroz`, `estoico_diario`, `riqueza_mental`), so the canonical slug regex was extended to `^[a-z0-9][a-z0-9_-]{1,62}[a-z0-9]$` to preserve legacy identity instead of renaming accounts. `PLAN.md` §7 was updated.

L4 (assistant): Kaml decodes the legacy numeric `params` values (`radius: 0.55`, `dim: 0.45`) into `Map<String, String>` as `"0.55"` and `"0.45"`; the canonical `params` map stores strings and cards parse them. Verified by `LegacyAccountImportTest`.

L5 (assistant): Verification evidence: `gradlew :core:accounts:test --tests '*LegacyAccountImportTest*'` passed (3 tests); `gradlew build` passed; `gradlew :cli:installDist` passed; a temp workspace `account import --legacy <fixtures>` imported all 3 accounts, printed the `bio_por_cuenta` warning, and `account list` showed lowercase `active`.

L6 (assistant): Commit `3043388` on `feat/legacy-import`; PR #1. CI passed on Ubuntu and Windows (`gradlew build`) for runs 46566293684 and 46566327495.
