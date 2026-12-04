plugins {
    alias(libs.plugins.cellsense.kotlin.jvm)
}

dependencies {
    implementation(projects.core.model)
    implementation(libs.javax.inject)
}
