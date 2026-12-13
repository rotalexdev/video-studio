pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
    // The owner's external rootLibs, exactly as in the main
    // settings (read-only). Precompiled script plugins get no
    // generated accessors for local catalogs in this Gradle
    // version, so convention scripts that need library coordinates
    // spell them out and mirror ../gradle/libs.versions.toml.
    versionCatalogs {
        create("rootLibs") {
            from("io.github.alexanderrotela20.catalog:version-catalog:1.2.7")
        }
    }
}

enableFeaturePreview("TYPESAFE_PROJECT_ACCESSORS")

rootProject.name = "build-logic"
