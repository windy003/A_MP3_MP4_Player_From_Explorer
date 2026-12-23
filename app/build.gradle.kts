plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.example.quickplayer"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.example.quickplayer"
        minSdk = 24
        targetSdk = 34
        versionCode = 1
        versionName = "2026/12/23-5"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        viewBinding = true
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("androidx.activity:activity-ktx:1.9.0")
    implementation("com.google.android.material:material:1.12.0")

    // Media3 ExoPlayer for audio/video playback
    implementation("androidx.media3:media3-exoplayer:1.4.0")
    implementation("androidx.media3:media3-ui:1.4.0")
    implementation("androidx.media3:media3-common:1.4.0")
    // MediaSessionService + MediaController so playback keeps running (and is
    // controllable from the lock screen) after the Activity stops, e.g. on screen lock.
    implementation("androidx.media3:media3-session:1.4.0")
}
