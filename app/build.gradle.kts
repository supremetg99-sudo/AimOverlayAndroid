plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.example.aimoverlay"
    compileSdk = 33

    defaultConfig {
        applicationId = "com.example.aimoverlay"
        minSdk = 26
        targetSdk = 33
        versionCode = 7
        versionName = "1.3.3"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }

    kotlinOptions {
        jvmTarget = "11"
    }
}
