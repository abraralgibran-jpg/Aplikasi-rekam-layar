plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "id.rekamlayar.app"
    compileSdk = 35

    // Kunci tanda tangan TIDAK ada di repo: dibaca dari variabel lingkungan (GitHub Secrets).
    // Kalau kunci tidak ada (mis. build dari fork / PR), otomatis pakai kunci debug supaya build tetap jalan.
    val keystoreFile = file(System.getenv("KEYSTORE_FILE") ?: "release-key.jks")
    val hasKey = keystoreFile.exists() && keystoreFile.length() > 0L &&
        !System.getenv("KEYSTORE_PASSWORD").isNullOrEmpty()

    defaultConfig {
        applicationId = "id.rekamlayar.app"
        minSdk = 29
        targetSdk = 34
        // di GitHub, versionCode = nomor build (selalu naik) supaya pembaruan bisa dideteksi
        versionCode = System.getenv("VERSION_CODE")?.toIntOrNull() ?: 1
        versionName = System.getenv("VERSION_NAME")?.ifBlank { null } ?: "1.5"
        // hanya bahasa yang dipakai: buang string terjemahan library lain (APK lebih kecil)
        resourceConfigurations += listOf("id", "en")
    }

    signingConfigs {
        if (hasKey) {
            create("release") {
                storeFile = keystoreFile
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
            signingConfig = if (hasKey) signingConfigs.getByName("release") else signingConfigs.getByName("debug")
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
    // memasang profil baseline bawaan Compose: buka aplikasi & gulir lebih mulus di rilis
    implementation("androidx.profileinstaller:profileinstaller:1.4.1")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    // Media3 (pustaka resmi Google): dipakai alat edit Rasio, Filter, Teks, Gabung video, Musik latar
    val m3 = "1.5.1"
    implementation("androidx.media3:media3-transformer:$m3")
    implementation("androidx.media3:media3-effect:$m3")
    implementation("androidx.media3:media3-common:$m3")
    implementation("androidx.media3:media3-exoplayer:$m3")
    // kamera depan (facecam)
    val camx = "1.4.0"
    implementation("androidx.camera:camera-core:$camx")
    implementation("androidx.camera:camera-camera2:$camx")
    implementation("androidx.camera:camera-lifecycle:$camx")
    implementation("androidx.camera:camera-view:$camx")
}
