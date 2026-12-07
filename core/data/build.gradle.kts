plugins {
    alias(libs.plugins.cellsense.android.library)
    alias(libs.plugins.cellsense.android.hilt)
}

android {
    namespace = "com.cellsense.core.data"
}

dependencies {
    implementation(projects.core.model)
    implementation(projects.core.common)
    implementation(projects.core.domain)
    implementation(projects.core.database)
    implementation(projects.core.datastore)
    implementation(projects.core.telemetry)
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.androidx.hilt.work)
    ksp(libs.androidx.hilt.compiler)
    implementation(libs.kotlinx.coroutines.android)
    testImplementation(libs.androidx.work.testing)
    testImplementation(libs.androidx.room.runtime)
    testImplementation(libs.androidx.room.ktx)
    testImplementation(libs.androidx.datastore.preferences)
    testImplementation(libs.androidx.test.ext.junit)
    testImplementation(libs.robolectric)
}
