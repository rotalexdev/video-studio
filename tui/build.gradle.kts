plugins {
    id("videostudio.kotlin-jvm")
    id("videostudio.kotlin-serialization")
    alias(rootLibs.plugins.compose)
    alias(rootLibs.plugins.compose.compiler)
    id("videostudio.lint")
    id("videostudio.coverage")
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

}


// Soft coverage floor from measured CI coverage (90.2% LINE
// in docs/lint-coverage.md), minus a 2-point margin.
kover {
    reports {
        verify {
            rule {
                bound {
                    minValue = 88
                }
            }
        }
    }
}
