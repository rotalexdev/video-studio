plugins {
    alias(rootLibs.plugins.android.application)
    alias(rootLibs.plugins.compose.compiler)
    id("videostudio.lint")
    id("videostudio.coverage")
}

android {
    namespace = "com.rotalex.videostudio.androidapp"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.rotalex.videostudio.androidapp"
        minSdk = 26
        targetSdk = 37
        versionCode = 1
        versionName = providers.gradleProperty("appVersion")
            .orElse(rootProject.providers.gradleProperty("appVersion")).get()
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures {
        compose = true
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

// AGP unit tests run on the JUnit Platform (the repo's tests are
// JUnit 5); testOptions.unitTests.all does not expose
// useJUnitPlatform() in AGP 9 Kotlin DSL, so configure tasks directly.
tasks.withType<org.gradle.api.tasks.testing.Test>().configureEach {
    if (name.startsWith("test")) {
        useJUnitPlatform()
    }
}

dependencies {
    implementation(projects.shared)
    implementation(projects.core.domain)
    implementation(platform(rootLibs.androidx.compose.bom))
    implementation(rootLibs.androidx.compose.ui)
    implementation(rootLibs.androidx.compose.material3)
    implementation(libs.androidx.activity.compose)
    testImplementation(kotlin("test"))
    testImplementation(libs.junit.jupiter)
    testRuntimeOnly(libs.junit.platform.launcher)
}

// Soft coverage floor from measured CI coverage (28.5% LINE
// in docs/lint-coverage.md), minus a 2-point margin.
kover {
    reports {
        verify {
            rule {
                bound {
                    minValue = 26
                }
            }
        }
    }
}
