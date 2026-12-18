plugins {
    id("com.android.application")   // Kotlin встроен в AGP 9, отдельный kotlin-android не нужен
}

android {
    namespace = "dev.labyrinth.watch"
    compileSdk = 36

    defaultConfig {
        applicationId = "dev.labyrinth.watch"
        minSdk = 30          // Wear OS 3+
        targetSdk = 36
        versionCode = 9
        versionName = "0.8.1-icon"
    }

    buildTypes {
        release { isMinifyEnabled = false }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    implementation(project(":core"))
}
