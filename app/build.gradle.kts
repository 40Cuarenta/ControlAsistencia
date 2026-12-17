plugins {
    id("com.android.application") version "9.1.0"
}

android {
    namespace = "edu.espe.alacena"
    compileSdk = 36

    defaultConfig {
        applicationId = "edu.espe.alacena"
        minSdk = 27
        targetSdk = 36
        versionCode = 1
        versionName = "1.0"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}
