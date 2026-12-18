plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.androidMultiplatformLibrary)
    `maven-publish`
}

kotlin {
    sourceSets.commonMain.dependencies { api(libs.okio) }
}
