plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.androidMultiplatformLibrary)
    `maven-publish`
}

kotlin {
    applyDefaultHierarchyTemplate()
    sourceSets.commonMain.dependencies { implementation(libs.kotlinx.coroutines.core) }
    val skiaMain by sourceSets.creating {
        dependsOn(sourceSets.commonMain.get())
        dependencies { implementation(libs.skiko) }
    }
    sourceSets.jvmMain.get().dependsOn(skiaMain)
    sourceSets.iosMain.get().dependsOn(skiaMain)
    sourceSets.webMain.get().dependsOn(skiaMain)
    sourceSets.jvmTest.dependencies { implementation(libs.compose.ui) }
}
