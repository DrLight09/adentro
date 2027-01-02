plugins {
    id("com.android.library")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "io.github.drlight09.adentro.ui"
    compileSdk { version = release(37) { minorApiLevel = 1 } }
    defaultConfig { minSdk = 30 }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures { compose = true }
}

dependencies {
    implementation(project(":core:media"))
    val bom = platform(libs.compose.bom)
    api(bom)
    api(libs.compose.ui)
    implementation("androidx.compose.animation:animation")
    api(libs.compose.foundation)
    api(libs.compose.material3)
}
