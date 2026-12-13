import org.gradle.api.file.DuplicatesStrategy

plugins {
    id("videostudio.kotlin-jvm")
    id("videostudio.kotlin-serialization")
    application
    id("videostudio.lint")
    id("videostudio.coverage")
}

application {
    mainClass.set("com.rotalex.videostudio.cli.MainKt")
}

val appVersion = providers.gradleProperty("appVersion")
    .orElse(rootProject.providers.gradleProperty("appVersion")).get()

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

}


// Portable fat jar: every runtime dependency merged into one
// executable archive (signatures/module metadata excluded). The
// release workflow publishes it next to the jpackage app images.
tasks.register<Jar>("fatJar") {
    group = "distribution"
    description = "Builds the portable all-in-one executable jar."
    archiveClassifier.set("all")
    duplicatesStrategy = DuplicatesStrategy.EXCLUDE
    manifest {
        attributes["Main-Class"] = "com.rotalex.videostudio.cli.MainKt"
    }
    from(sourceSets.main.get().output)
    dependsOn(configurations.runtimeClasspath)
    from(
        configurations.runtimeClasspath.get().map { dependency ->
            if (dependency.isDirectory) dependency else zipTree(dependency)
        },
    ) {
        exclude(
            "META-INF/*.SF",
            "META-INF/*.DSA",
            "META-INF/*.RSA",
            "META-INF/INDEX.LIST",
            "module-info.class",
        )
    }
}

// Native distributions via jpackage (bundled runtime). Requires a
// JDK with jpackage on PATH (JDK 21 in CI). The release version must
// be a plain numeric dotted version for jpackage/MSI acceptance.
// Installer types are OS-bound: deb/rpm on Linux (needs fakeroot and
// rpmbuild on the host), msi/exe on Windows (needs WiX Toolset).
fun registerJpackageTask(
    taskName: String,
    type: String,
    destSubdir: String,
    extraArgs: List<String> = emptyList(),
): TaskProvider<Exec> = tasks.register<Exec>(taskName) {
    group = "distribution"
    description = "Builds the jpackage $type distribution under build/$destSubdir/."
    dependsOn("fatJar")
    val fatJar = tasks.named<Jar>("fatJar").get()
    val destDir = layout.buildDirectory.dir(destSubdir)
    workingDir = projectDir
    commandLine(
        listOf(
            "jpackage",
            "--type", type,
            "--input", fatJar.destinationDirectory.get().asFile.absolutePath,
            "--dest", destDir.get().asFile.absolutePath,
            "--name", "video-studio",
            "--main-jar", fatJar.archiveFileName.get(),
            "--main-class", "com.rotalex.videostudio.cli.MainKt",
            "--app-version", appVersion,
            "--vendor", "video-studio",
        ) + extraArgs,
    )
    outputs.dir(destDir)
    outputs.upToDateWhen { false }
}

registerJpackageTask("jpackageImage", "app-image", "jpackage")
registerJpackageTask(
    "jpackageDeb",
    "deb",
    "jpackage-deb",
    listOf("--linux-deb-maintainer", "video-studio contributors"),
)
registerJpackageTask(
    "jpackageRpm",
    "rpm",
    "jpackage-rpm",
    listOf("--linux-rpm-license-type", "Apache-2.0"),
)
registerJpackageTask("jpackageMsi", "msi", "jpackage-msi")
registerJpackageTask("jpackageExe", "exe", "jpackage-exe")

// Soft coverage floor from measured CI coverage (20.4% LINE
// in docs/lint-coverage.md), minus a 2-point margin.
kover {
    reports {
        verify {
            rule {
                bound {
                    minValue = 18
                }
            }
        }
    }
}
