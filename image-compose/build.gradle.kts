plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.androidMultiplatformLibrary)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
    `maven-publish`
}

kotlin {
    sourceSets.commonMain.dependencies {
        api(project(":image-core"))
        api(libs.compose.foundation)
        implementation(libs.compose.material3)
        implementation(libs.coil.compose)
        implementation(libs.coil.network)
        implementation(libs.ktor.core)
        implementation(libs.okio)
    }
    sourceSets.androidMain.dependencies { implementation(libs.ktor.okhttp) }
    sourceSets.jvmMain.dependencies { implementation(libs.ktor.okhttp) }
    sourceSets.iosMain.dependencies { implementation(libs.ktor.darwin) }
    sourceSets.webMain.dependencies { implementation(libs.ktor.js) }
    sourceSets.jvmTest.dependencies { implementation(libs.compose.ui) }
}
