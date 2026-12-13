plugins {
    id("videostudio.kotlin-jvm")
    id("videostudio.kotlin-serialization")
    id("videostudio.lint")
    id("videostudio.coverage")
}

dependencies {
    implementation(projects.core.domain)
    implementation(rootLibs.kotlinx.serialization.core)
    implementation(rootLibs.kotlinx.serialization.json)

}

