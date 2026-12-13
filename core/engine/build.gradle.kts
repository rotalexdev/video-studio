plugins {
    id("videostudio.kotlin-jvm")
    id("videostudio.kotlin-serialization")
    id("videostudio.lint")
    id("videostudio.coverage")
}

dependencies {
    implementation(projects.core.domain)
    implementation(projects.core.accounts)
    implementation(projects.core.data)
    implementation(libs.kaml)
    implementation(rootLibs.kotlinx.serialization.core)
    implementation(rootLibs.kotlinx.serialization.json)
    implementation(libs.kotlinx.coroutines.core)

    testImplementation(projects.render.cards)
    testImplementation(libs.mockk)
}


// Soft coverage floor from measured CI coverage (93.2% LINE
// in docs/lint-coverage.md), minus a 2-point margin.
kover {
    reports {
        verify {
            rule {
                bound {
                    minValue = 91
                }
            }
        }
    }
}
