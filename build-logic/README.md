# build-logic — convention plugins

Included build holding the precompiled script plugins every module
shares, so each convention lives in exactly one place:

- `videostudio.kotlin-jvm` — Kotlin/JVM plugin, JDK 21 toolchain,
  and the repo-wide JUnit 5 test stack
  (`kotlin("test")` + JUnit Jupiter + platform launcher, platform
  execution). Used by the plain JVM modules.
- `videostudio.kotlin-serialization` — the Kotlin serialization
  compiler plugin.
- `videostudio.kmp` — applies the Kotlin Multiplatform plugin;
  target definitions stay per module because they genuinely differ
  (browser/executable/Android-library subsets).

Versions come from the same catalogs as the main build (the
owner's external `rootLibs`, read-only here, and the project-local
`libs` shared via `../gradle/libs.versions.toml`), wired in
`build-logic/settings.gradle.kts`. The main `settings.gradle.kts`
includes this build from `pluginManagement`, so consumers apply
plugins by id with no version.

Deliberately not conventions (yet): Compose plugin application and
Android application/library setup stay explicit in their modules —
their configurations differ enough that an abstraction would hide
more than it saves today. Lint/coverage plugins (audit lote 2,
item 4) are expected to land here as additional conventions.
