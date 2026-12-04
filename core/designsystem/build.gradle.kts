plugins {
    alias(libs.plugins.cellsense.android.library)
    alias(libs.plugins.cellsense.android.compose)
    alias(libs.plugins.roborazzi)
}

android {
    namespace = "com.cellsense.core.designsystem"
}

roborazzi {
    outputDir.set(file("src/test/snapshots"))
}
