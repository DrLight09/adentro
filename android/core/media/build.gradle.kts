plugins {
    id("com.android.library")
}

android {
    namespace = "io.github.drlight09.adentro.media"
    compileSdk { version = release(37) { minorApiLevel = 1 } }
    defaultConfig { minSdk = 30 }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    api(libs.lifecycle.viewmodel.compose)
    testImplementation(libs.junit)
}
