plugins {
    alias(rootLibs.plugins.kotlin.jvm)
    alias(rootLibs.plugins.kotlin.serialization)
    alias(rootLibs.plugins.compose)
    alias(rootLibs.plugins.compose.compiler)
}

kotlin {
    jvmToolchain(21)
}

dependencies {
    implementation(projects.core.domain)
    implementation(projects.core.accounts)
    implementation(projects.core.data)
    implementation(projects.core.engine)
    implementation(projects.remote)
    implementation(libs.mosaic.runtime)
    implementation(libs.mordant)
    implementation(rootLibs.kotlinx.serialization.core)
    implementation(rootLibs.kotlinx.serialization.json)

    testImplementation(kotlin("test"))
    testImplementation(libs.junit.jupiter)
    testRuntimeOnly(libs.junit.platform.launcher)
}

tasks.test {
    useJUnitPlatform()
}
