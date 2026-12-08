plugins {
    alias(rootLibs.plugins.kotlin.jvm)
    alias(rootLibs.plugins.compose)
    alias(rootLibs.plugins.compose.compiler)
}

kotlin {
    jvmToolchain(21)
}

dependencies {
    implementation(projects.core.domain)
    implementation(rootLibs.jetbrains.compose.ui)
    implementation(rootLibs.jetbrains.compose.foundation)
    implementation(rootLibs.jetbrains.compose.material3)
    implementation(rootLibs.jetbrains.compose.ui.tooling.preview)

    testImplementation(kotlin("test"))
    testImplementation(libs.junit.jupiter)
    testImplementation(projects.core.engine)
    testRuntimeOnly(libs.junit.platform.launcher)
}

tasks.test {
    useJUnitPlatform()
}

// Bundle the card .kt sources as resources so the render service can
// hand them to the fast-compose binary via --source-root at runtime
// (the binary renders generated chunk sources from source, §7.3).
val copyCardSources by tasks.registering(Copy::class) {
    from("src/main/kotlin")
    include("**/*.kt")
    into(layout.buildDirectory.dir("generated/render-card-sources/render-cards-sources"))
}

tasks.processResources {
    dependsOn(copyCardSources)
    from(layout.buildDirectory.dir("generated/render-card-sources"))
}
