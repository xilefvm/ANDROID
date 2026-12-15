import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "app.kylqex"
    compileSdk { version = release(37) { minorApiLevel = 2 } }

    defaultConfig {
        applicationId = "app.kylqex"
        minSdk = 29
        targetSdk = 37
        versionCode = 5
        versionName = "1.4"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        // Solo ARM64: el teléfono objetivo lo es y las bibliotecas de x86_64 y ARMv7 pesan unos 30 MB.
        ndk { abiFilters += listOf("arm64-v8a") }
    }

    // Las credenciales y la clave privada se guardan fuera del control de versiones.
    val keys = rootProject.file("keystore.properties").takeIf { it.exists() }
        ?.let { f -> Properties().apply { f.inputStream().use { load(it) } } }
    signingConfigs {
        if (keys != null) create("release") {
            storeFile = file(keys.getProperty("storeFile"))
            storePassword = keys.getProperty("storePassword")
            keyAlias = keys.getProperty("keyAlias")
            storeType = keys.getProperty("storeType", "JKS")
            keyPassword = keys.getProperty("keyPassword")
        }
    }

    buildTypes {
        debug {
            // Cobertura de los tests unitarios (informe JaCoCo: createDebugUnitTestCoverageReport).
            enableUnitTestCoverage = true
            enableAndroidTestCoverage = true
            // Mismo firmado que la release (si existe keystore.properties): se puede instalar encima sin borrar datos.
            signingConfig = signingConfigs.findByName("release")
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.findByName("release")
        }
    }
    buildFeatures { compose = true }
    testOptions { unitTests.isIncludeAndroidResources = true }
    packaging { jniLibs { useLegacyPackaging = false } }
}

dependencies {
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.material3)
    implementation(libs.compose.icons)
    implementation(libs.compose.ui.tooling.preview)
    debugImplementation(libs.compose.ui.tooling)
    implementation(libs.activity.compose)
    implementation(libs.lifecycle.viewmodel.compose)
    implementation(libs.lifecycle.runtime.compose)
    implementation(libs.litertlm)
    implementation(libs.mediapipe.imagegen)
    implementation(libs.serialization.json)
    implementation(libs.work.runtime)
    implementation(libs.pdfbox.android)
    implementation(libs.core.ktx)
    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.compose.ui.test.junit4)
    testImplementation(libs.work.testing)
    debugImplementation(libs.compose.ui.test.manifest)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.ext.junit)
}
