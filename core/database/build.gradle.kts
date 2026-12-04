plugins {
    alias(libs.plugins.cellsense.android.library)
    alias(libs.plugins.cellsense.android.hilt)
    alias(libs.plugins.cellsense.android.room)
}

android {
    namespace = "com.cellsense.core.database"
}

dependencies {
    implementation(projects.core.model)
    implementation(projects.core.common)
    implementation(libs.kotlinx.coroutines.android)
    testImplementation(libs.androidx.test.ext.junit)
    testImplementation(libs.robolectric)
}
