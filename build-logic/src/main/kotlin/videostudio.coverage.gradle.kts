plugins {
    id("org.jetbrains.kotlinx.kover")
}

// Coverage convention: Kover measures JVM/Android targets only
// (JS/Wasm have no coverage by design). Each applying module
// declares its own soft verify bound in its build file, set from
// the coverage actually measured in CI (docs/lint-coverage.md) —
// never an aspirational number. No merging config: it breaks the
// configuration cache, so verification is strictly per module.
