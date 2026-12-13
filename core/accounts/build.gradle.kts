plugins {
    id("videostudio.kotlin-jvm")
    id("videostudio.kotlin-serialization")
    id("videostudio.lint")
    id("videostudio.coverage")
}

dependencies {
    implementation(projects.core.domain)
    implementation(rootLibs.kotlinx.serialization.core)
    implementation(libs.kaml)

}


// Soft coverage floor from measured CI coverage (95.2% LINE
// in docs/lint-coverage.md), minus a 2-point margin.
kover {
    reports {
        verify {
            rule {
                bound {
                    minValue = 93
                }
            }
        }
    }
}
