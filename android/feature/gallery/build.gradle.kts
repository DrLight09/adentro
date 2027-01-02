plugins {
    id("com.android.library")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "io.github.drlight09.adentro.gallery"
    compileSdk { version = release(37) { minorApiLevel = 1 } }
    defaultConfig { minSdk = 30 }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures { compose = true }
}

dependencies {
    implementation("androidx.compose.animation:animation")
    val bom = platform(libs.compose.bom)
    implementation(bom)
    implementation(project(":core:ui"))
    api(project(":core:media"))
    implementation(libs.activity.compose)
    implementation(libs.lifecycle.runtime.compose)
}
