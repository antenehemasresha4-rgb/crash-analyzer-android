plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.antenehe.jetxcompanion"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.antenehe.jetxcompanion.v130"
        minSdk = 23
        targetSdk = 36
        versionCode = 11
        versionName = "1.5.5"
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
    // Bundled Latin OCR model: multiplier digits are processed offline on-device.
    implementation("com.google.mlkit:text-recognition:16.0.1")
    testImplementation("junit:junit:4.13.2")
}
