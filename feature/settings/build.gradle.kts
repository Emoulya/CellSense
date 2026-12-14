plugins {
    alias(libs.plugins.cellsense.android.feature)
}

android {
    namespace = "com.cellsense.feature.settings"
}

dependencies {
    implementation(libs.androidx.activity.compose)
}
