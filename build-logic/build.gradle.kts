plugins {
    `kotlin-dsl`
}

// Precompiled script plugins cannot resolve catalog aliases inside
// their plugins {} blocks (the extracted block compiles without
// accessors), so the external plugins are carried as ordinary
// dependencies and applied by id() from the convention scripts.
// Versions still come from the owner's rootLibs catalog.
dependencies {
    implementation("org.jetbrains.kotlin.jvm:org.jetbrains.kotlin.jvm.gradle.plugin:${rootLibs.versions.kotlin.get()}")
    implementation("org.jetbrains.kotlin.multiplatform:org.jetbrains.kotlin.multiplatform.gradle.plugin:${rootLibs.versions.kotlin.get()}")
    implementation("org.jetbrains.kotlin.plugin.serialization:org.jetbrains.kotlin.plugin.serialization.gradle.plugin:${rootLibs.versions.kotlin.get()}")
    implementation("io.gitlab.arturbosch.detekt:io.gitlab.arturbosch.detekt.gradle.plugin:${libs.versions.detekt.get()}")
    implementation("org.jlleitschuh.gradle.ktlint:org.jlleitschuh.gradle.ktlint.gradle.plugin:${libs.versions.ktlintGradle.get()}")
    implementation("org.jetbrains.kotlinx.kover:org.jetbrains.kotlinx.kover.gradle.plugin:${libs.versions.kover.get()}")
}

repositories {
    google()
    mavenCentral()
    gradlePluginPortal()
}
