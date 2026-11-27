plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.draxxer.lectorpantalla"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.draxxer.lectorpantalla"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "1.0"
    }

    buildTypes {
        release { isMinifyEnabled = false }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.activity:activity-ktx:1.9.3")
    // OCR dentro del móvil (alfabeto latino, modelo incluido: funciona sin internet)
    implementation("com.google.mlkit:text-recognition:16.0.1")
    // Detectar el idioma y traducir al español, también dentro del móvil
    implementation("com.google.mlkit:language-id:17.0.6")
    implementation("com.google.mlkit:translate:17.0.3")
}
