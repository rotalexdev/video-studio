plugins {
    id("io.gitlab.arturbosch.detekt")
    id("org.jlleitschuh.gradle.ktlint")
}

// One shared detekt configuration for the whole repo; baselines are
// per module (config/detekt/baseline.xml inside each module) so a
// new module starts from its own generated baseline, not airmail
// suppressions from other modules. ktlint's baseline is likewise
// per module. Both tools wire into `check`, so the CI build is the
// gate; see docs/lint-coverage.md for the selection evidence.
detekt {
    config.setFrom(rootProject.layout.projectDirectory.file("config/detekt/detekt.yml"))
    baseline = layout.projectDirectory.file("config/detekt/baseline.xml").asFile
    parallel = true
}

ktlint {
    baseline.set(layout.projectDirectory.file("ktlint-baseline.xml"))
}
