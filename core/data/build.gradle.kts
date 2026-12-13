plugins {
    id("videostudio.kotlin-jvm")
    id("videostudio.kotlin-serialization")
}

dependencies {
    implementation(projects.core.domain)
    implementation(rootLibs.kotlinx.serialization.core)
    implementation(rootLibs.kotlinx.serialization.json)

}

