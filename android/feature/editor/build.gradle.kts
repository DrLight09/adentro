plugins {
    id("com.android.library")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "io.github.drlight09.adentro.edit"
    compileSdk { version = release(37) { minorApiLevel = 1 } }
    defaultConfig { minSdk = 30 }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures { compose = true }
    lint { disable += "UnsafeOptInUsageError" }
}

dependencies {
    val bom = platform(libs.compose.bom)
    implementation(bom)
    implementation(project(":core:ui"))
    implementation(project(":core:media"))
    implementation(libs.lifecycle.viewmodel.compose)
    implementation(libs.activity.compose)
    implementation(libs.lifecycle.runtime.compose)
    implementation(libs.media3.common)
    implementation(libs.media3.exoplayer)
    implementation(project(":core:editor"))
    implementation(libs.media3.transformer)
    implementation(libs.media3.effect)
}
