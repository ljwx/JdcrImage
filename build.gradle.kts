import org.jetbrains.kotlin.gradle.ExperimentalWasmDsl
import com.android.build.api.dsl.KotlinMultiplatformAndroidLibraryTarget
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension

plugins {
    `maven-publish`
    alias(libs.plugins.androidApplication) apply false
    alias(libs.plugins.androidMultiplatformLibrary) apply false
    alias(libs.plugins.kotlinMultiplatform) apply false
    alias(libs.plugins.composeMultiplatform) apply false
    alias(libs.plugins.composeCompiler) apply false
}

val libraryGroup = providers.gradleProperty("group").getOrElse("com.github.ljwx.JdcrImage")
val libraryVersion = providers.gradleProperty("version").getOrElse("0.1.0-SNAPSHOT")
val libraries = listOf("image-core", "image-compose", "image-processing")

publishing.publications.create<MavenPublication>("aggregate") {
    groupId = "com.github.ljwx"
    artifactId = rootProject.name
    version = libraryVersion
    pom.withXml {
        val dependencies = asNode().appendNode("dependencies")
        libraries.forEach { module ->
            dependencies.appendNode("dependency").apply {
                appendNode("groupId", libraryGroup)
                appendNode("artifactId", module)
                appendNode("version", libraryVersion)
            }
        }
    }
}

val kotlinTest = libs.kotlin.test
val junit = libs.junit
subprojects {
    pluginManager.withPlugin("com.android.kotlin.multiplatform.library") {
        group = libraryGroup
        version = libraryVersion
        extensions.configure<KotlinMultiplatformExtension> {
            jvmToolchain(17)
            jvm()
            js { browser() }
            @OptIn(ExperimentalWasmDsl::class)
            wasmJs { browser() }
            iosArm64()
            iosSimulatorArm64()
            targets.withType<KotlinMultiplatformAndroidLibraryTarget>().configureEach {
                namespace = "com.jdcr.image." + project.name.substringAfter("-")
                compileSdk { version = release(37) { minorApiLevel = 1 } }
                minSdk = 24
                compilerOptions { jvmTarget = JvmTarget.JVM_17 }
                withHostTest {}
            }
            sourceSets.getByName("commonTest").dependencies { implementation(kotlinTest) }
            sourceSets.getByName("androidHostTest").apply {
                dependencies { implementation(junit) }
            }
        }
    }
}
