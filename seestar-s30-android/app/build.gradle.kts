plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.seestar.s30pro.alpaca"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.seestar.s30pro.alpaca"
        minSdk = 26
        targetSdk = 34
        versionCode = 17
        versionName = "3.5.0"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            isDebuggable = false
            signingConfig = signingConfigs.getByName("debug")
        }
        debug {
            isDebuggable = true
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
}

dependencies {
    // Zero external runtime libraries — uses only the Android SDK & Kotlin stdlib!
}
