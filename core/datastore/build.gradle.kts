plugins {
    alias(libs.plugins.cellsense.android.library)
    alias(libs.plugins.cellsense.android.hilt)
}

android {
    namespace = "com.cellsense.core.datastore"
}

dependencies {
    implementation(projects.core.model)
    implementation(projects.core.common)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.kotlinx.coroutines.android)
}
