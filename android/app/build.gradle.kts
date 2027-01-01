plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

// La clave llega por variables de entorno (secretos de GitHub). Nunca está en el repositorio.
val keystore: String? = System.getenv("ADENTRO_KEYSTORE")?.takeIf { it.isNotBlank() }

android {
    namespace = "io.github.drlight09.adentro.app"
    compileSdk { version = release(37) { minorApiLevel = 1 } }

    defaultConfig {
        applicationId = "io.github.drlight09.adentro.app" // definitivo: no cambiar (ver docs/DECISIONES.md)
        minSdk = 30
        targetSdk = 36
        versionCode = System.getenv("GITHUB_RUN_NUMBER")?.toInt() ?: 1
        versionName = "0.1." + (System.getenv("GITHUB_RUN_NUMBER") ?: "local")
    }
    signingConfigs {
        if (keystore != null) create("fija") {
            storeFile = file(keystore)
            storeType = "PKCS12"
            storePassword = System.getenv("ADENTRO_STORE_PASSWORD")
            keyAlias = System.getenv("ADENTRO_KEY_ALIAS")
            keyPassword = System.getenv("ADENTRO_STORE_PASSWORD")
        }
    }
    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            signingConfig = signingConfigs.findByName("fija")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures { compose = true }
    dependenciesInfo { includeInApk = false; includeInBundle = false }
}

dependencies {
    val bom = platform(libs.compose.bom)
    implementation(bom)
    implementation(project(":core:ui"))
    implementation(project(":core:media"))
    implementation(project(":feature:gallery"))
    implementation(project(":feature:duplicates"))
    implementation(project(":feature:viewer"))
    implementation(project(":feature:editor"))
    implementation(libs.activity.compose)
    implementation(libs.lifecycle.runtime.compose)
}
