plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}
android {
    namespace = "com.example.consumptionbrake"
    compileSdk = 34
    defaultConfig {
        applicationId = "com.example.consumptionbrake"
        minSdk = 26
        targetSdk = 34
        versionCode = 4
        versionName = "0.8"
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}
dependencies {
    implementation("androidx.appcompat:appcompat:1.7.0")
}
