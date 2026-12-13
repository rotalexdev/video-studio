pluginManagement {
    includeBuild("build-logic")
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    // Settings repositories are the fallback for project modules;
    // no repositories-mode restriction is set because Gradle 9
    // rejects the Kotlin/JS plugin's Node.js distribution repository
    // as "added by unknown code" under PREFER_SETTINGS and
    // FAIL_ON_PROJECT_REPOS. The plugin's project-level repository
    // resolves Node with the default mode.
    repositories {
        google()
        mavenCentral()
        ivy {
            name = "Distributions at https://nodejs.org/dist"
            url = uri("https://nodejs.org/dist")
            patternLayout {
                artifact("v[revision]/[artifact]-[revision]-[classifier].[ext]")
            }
            metadataSources { artifact() }
        }
    }
    versionCatalogs {
        create("rootLibs") {
            from("io.github.alexanderrotela20.catalog:version-catalog:1.2.7")
        }
    }
}

enableFeaturePreview("TYPESAFE_PROJECT_ACCESSORS")

rootProject.name = "video-studio"

include(":core:domain")
include(":core:accounts")
include(":core:data")
include(":core:engine")
include(":render:cards")
include(":studio:server")
include(":studio:web")
include(":cli")
// The fast-compose spike is a completed feasibility proof, not part
// of the product build. It is excluded by default; opt in with
// -PincludeSpike=true (see spike/cmp-render/README.md).
if (gradle.startParameter.projectProperties.containsKey("includeSpike")) {
    include(":spike:cmp-render")
}
include(":shared")
include(":desktopApp")
include(":androidApp")
include(":webApp")
include(":remote")
include(":tui")
