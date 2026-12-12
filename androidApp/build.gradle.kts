plugins {
    alias(rootLibs.plugins.android.application)
    alias(rootLibs.plugins.compose.compiler)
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
    testOptions {
        unitTests.all {
            useJUnitPlatform()
        }
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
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
