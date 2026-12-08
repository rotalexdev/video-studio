pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    // PREFER_SETTINGS (not FAIL_ON_PROJECT_REPOS): the Kotlin/JS
    // plugin registers the Node.js distribution Ivy repository on
    // the project, which FAIL_ON_PROJECT_REPOS rejects. Declaring
    // the same repository here lets Node resolution use settings.
    repositoriesMode.set(RepositoriesMode.PREFER_SETTINGS)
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
