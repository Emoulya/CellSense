plugins {
    alias(libs.plugins.cellsense.android.library)
    alias(libs.plugins.cellsense.android.hilt)
}

android {
    namespace = "com.cellsense.core.common"
}

dependencies {
    implementation(projects.core.model)
    implementation(libs.kotlinx.coroutines.android)
}
