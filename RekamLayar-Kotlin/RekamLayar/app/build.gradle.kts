plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "id.rekamlayar.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "id.rekamlayar.app"
        minSdk = 29
        targetSdk = 34
        versionCode = 1
        versionName = "1.1"
        // hanya bahasa yang dipakai: buang string terjemahan library lain (APK lebih kecil)
        resourceConfigurations += listOf("id", "en")
signingConfigs {
        create("release") {
            val keystorePath = System.getenv("KEYSTORE_FILE") ?: "release-key.jks"
            storeFile = file(keystorePath)
            storePassword = System.getenv("KEYSTORE_PASSWORD")
            keyAlias = System.getenv("KEY_ALIAS")
            keyPassword = System.getenv("KEY_PASSWORD")
        }
    }
    }
    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // Ditandatangani kunci debug supaya APK release bisa langsung dipasang
            signingConfig = signingConfigs.getByName("release")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { compose = true }
    lint { abortOnError = false }
    packaging {
        resources { excludes += setOf("/META-INF/{AL2.0,LGPL2.1}", "/DebugProbesKt.bin") }
    }
    // info dependensi tidak perlu ada di dalam APK
    dependenciesInfo { includeInApk = false; includeInBundle = false }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    // kamera depan (facecam)
    val camx = "1.4.0"
    implementation("androidx.camera:camera-core:$camx")
    implementation("androidx.camera:camera-camera2:$camx")
    implementation("androidx.camera:camera-lifecycle:$camx")
    implementation("androidx.camera:camera-view:$camx")
}
