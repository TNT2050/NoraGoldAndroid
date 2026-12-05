// Build pipeline refresh: non-blocking coin analysis fix.
plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}
val coinApiBaseUrl = providers.gradleProperty("COIN_API_BASE_URL").orElse("").get()

android {
    namespace = "ir.noragold.coinscanner"
    compileSdk = 35
    buildFeatures {
        buildConfig = true
    }
    defaultConfig {
        buildConfigField("String", "COIN_API_BASE_URL", "\"$coinApiBaseUrl\"")
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    defaultConfig {
        applicationId = "ir.noragold.coinscanner"
        minSdk = 26
        targetSdk = 35
        versionCode = 20
        versionName = "2.0"
    }
}
dependencies {
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-ktx:1.10.0")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("androidx.camera:camera-core:1.4.1")
    implementation("androidx.camera:camera-camera2:1.4.1")
    implementation("androidx.camera:camera-lifecycle:1.4.1")
    implementation("androidx.camera:camera-view:1.4.1")
    implementation("com.google.android.material:material:1.12.0")
    implementation("org.opencv:opencv:4.10.0")
}
