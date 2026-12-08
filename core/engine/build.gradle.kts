plugins {
    alias(rootLibs.plugins.kotlin.jvm)
    alias(rootLibs.plugins.kotlin.serialization)
}

kotlin {
    jvmToolchain(21)
}

dependencies {
    implementation(projects.core.domain)
    implementation(projects.core.accounts)
    implementation(projects.core.data)
    implementation(libs.kaml)
    implementation(rootLibs.kotlinx.serialization.core)
    implementation(rootLibs.kotlinx.serialization.json)
    implementation(libs.kotlinx.coroutines.core)

    testImplementation(projects.render.cards)
    testImplementation(kotlin("test"))
    testImplementation(libs.junit.jupiter)
    testRuntimeOnly(libs.junit.platform.launcher)
}

tasks.test {
    useJUnitPlatform()
}
