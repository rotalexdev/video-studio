import org.gradle.api.file.DuplicatesStrategy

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

val appVersion = providers.gradleProperty("appVersion").getOrElse("0.2.0-SNAPSHOT")

// ReplaceTokens (not an expand closure) keeps processResources
// compatible with the configuration cache; the cli module ships a
// single text resource, so filtering the whole task is safe.
tasks.processResources {
    inputs.property("appVersion", appVersion)
    filter<org.apache.tools.ant.filters.ReplaceTokens>(
        "tokens" to mapOf("appVersion" to appVersion),
    )
}

// Compose desktop transitive jars can arrive under the same file
// name from two versions; keep the first copy in distributions.
distributions {
    main {
        contents {
            duplicatesStrategy = DuplicatesStrategy.EXCLUDE
        }
    }
}

dependencies {
    implementation(projects.core.domain)
    implementation(projects.core.accounts)
    implementation(projects.core.data)
    implementation(projects.core.engine)
    implementation(projects.render.cards)
    implementation(projects.studio.server)
    implementation(projects.remote)
    implementation(projects.tui)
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
