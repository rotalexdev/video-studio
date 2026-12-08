plugins {
    alias(rootLibs.plugins.kotlin.jvm)
    alias(rootLibs.plugins.kotlin.serialization)
    application
}

kotlin {
    jvmToolchain(21)
}

application {
    mainClass.set("com.rotalex.videostudio.cli.MainKt")
}

dependencies {
    implementation(projects.core.domain)
    implementation(projects.core.accounts)
    implementation(projects.core.data)
    implementation(projects.core.engine)
    implementation(projects.render.cards)
    implementation(libs.clikt)
    implementation(libs.kotlinx.coroutines.core)
    implementation(rootLibs.kotlinx.serialization.core)
    implementation(rootLibs.kotlinx.serialization.json)

    testImplementation(kotlin("test"))
    testImplementation(libs.junit.jupiter)
    testRuntimeOnly(libs.junit.platform.launcher)
}

tasks.test {
    useJUnitPlatform()
}
