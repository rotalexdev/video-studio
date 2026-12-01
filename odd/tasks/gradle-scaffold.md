# Gradle scaffold

Objective: Bootstrap the `video-studio` Kotlin/JVM multi-module Gradle project from `PLAN.md`, with zero accounts by default and a working CLI.
Branch: `main` (initial commit and private repo push authorized by L8; later work via PR).
Delivery strategy: `ask-on-risk`.
Test runner: Gradle `test` (JUnit 5 + `kotlin.test`).

## Specs

S1. The repository builds with the Gradle 9.6.1 wrapper and Kotlin 2.4.0 on Windows and Linux. Windows builds run through `powershell.exe -NoProfile -Command "Set-Location '<repo>'; .\gradlew.bat <task>"`; Gradle is never run from WSL.
S2. Modules: `core/domain`, `core/accounts`, `core/data`, `core/engine`, `cli`; pure JVM; no Android or KMP. `cli` is an application exposing `version`, `doctor`, `config`, `inspect`, and `account` commands.
S3. Accounts are N, zero by default: `accounts/` is empty; `account list --json` returns `[]`; `doctor` reports zero accounts without failing. Tests create accounts only in temporary directories.
S4. Canonical account storage is `accounts/<id>/` with `account.yml`, `bible.yml`, and `series/*.yml`. `AccountStore` supports `list`, `get`, `create`, `update`, `delete`, `validate`, `exportBundle`, and `importBundle`. Export/import is a deterministic zip. Legacy `cuentas.yml` import is deferred to Phase 1.
S5. All authored artifacts are English; legacy data stays Spanish; CLI output is English; chat replies are Spanish.
S6. No commit is made unless the user explicitly asks. L8 authorizes the initial commit and the private GitHub repo push; later work uses pull requests.
S7. Canonical YAML keys are English (`voice`, `recipe`, `band`, `publication`, `theme`, `stacking`, `style`, `target`, `max_words`, `average_max`, `preferred_vocab`, `avoided_vocab`, `extra_rules`); legacy Spanish keys stay in the read-only import sources and are mapped by the importer.

## Tasks

| ID | Spec | Route | Status | Evidence |
|---|---|---|---|---|
| T1 | S1 | inline | completed | `gradlew build` succeeded; wrapper 9.6.1; Kotlin 2.4.0 |
| T2 | S2 | inline | completed | `:core:domain`, `:core:accounts`, `:core:data`, `:core:engine`, `:cli` compile; `:cli:installDist` |
| T3 | S3 | inline | completed | `doctor --json` reports `accounts: 0`, `accountsConfigured: false` |
| T4 | S4 | inline | completed | `FileAccountStoreTest` passes; export is deterministic; export/import round trip |
| T5 | S2 | inline | completed | `version`, `doctor`, `config`, `inspect`, `account`; add/list/show/validate/export/import/remove verified in a temp workspace |
| T6 | S5 | inline | completed | README, LICENSE, CI workflow |
| T7 | S1 | inline | completed | `gradlew build` successful in 1m 46s |
| T8 | S7 | inline | completed | Canonical YAML keys are English; validation messages, CLI output, tests, README, and PLAN updated |

## Log

L1 (user, verbatim): "quiero cambiar algo, eso de que se aten solo a 3 cuentas no me gusta, quiero que sea escalable, y por defecto nuestro cli, no tenga ninguna cuenta, exepto en los test obviamente para testear, pero es en el lado del test, pero que sea posible añadir cuentas nuevas con las configuraciones necesarias, via cli, tui o web, eso quiero, y que se pueda exportar e importar"

L2 (user, verbatim): "si" — approves the scalable account model and the §23 defaults, and asks to start the Gradle scaffold.

L3 (user, verbatim): "ahi fjate de nuevo, ya te puse los archivos necesarios de gradle en el local, ahora deveria andar" — the Gradle wrapper files are now present.

L4 (assistant): Created this scaffold feature document before the first source write. The full specification remains `PLAN.md`.

L5 (assistant): The first build failed on the kaml 0.104.0 API (`Yaml { ... }` is not available) and on Java `Stream.mapNotNull`. Replaced them with `Yaml(configuration = YamlConfiguration(encodeDefaults = true))` and a `toList()` conversion; `gradlew build` then passed.

L6 (assistant): Verified the CLI in a temporary workspace. `doctor --json` reported zero accounts; `account add/list/show/validate/export/import/remove` worked; the tests cover the deterministic export and the export/import round trip. The installed `cli.bat` needs JDK 21 via `JAVA_HOME`; `gradlew :cli:run` uses the daemon JDK 21.

L7 (assistant): Known deviation: kaml 0.104.0 has no `explicitNulls` setting, so `account.yml` emits `publication: null` and `notes: null`. `PLAN.md` prefers omitted nulls; revisit when upgrading kaml or adding custom serializers.

L8 (user, verbatim): "bueno, y los nombres en el .yml migra ingles si hay en español, luego ya comitealo, sube el repo a github creando un repo privado, luego ya trabajr solo via PR usando gh prs"

L9 (assistant): Migrated the canonical YAML keys to English and kept the legacy Spanish keys in the read-only import sources. Updated the domain serializers, validation messages, CLI output, tests, README, and `PLAN.md`. Next: build, initial commit, private GitHub repository, push, and pull-request-only workflow.
