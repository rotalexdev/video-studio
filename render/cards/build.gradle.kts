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
