plugins {
    id("com.android.application") version "8.9.2"
}

android {
    namespace = "com.buddyapps.aetherprivacy"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.buddyapps.aetherprivacy"
        minSdk = 31
        targetSdk = 36
        versionCode = 5
        versionName = "1.4"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildTypes {
        getByName("debug") {
            isMinifyEnabled = false
        }
        getByName("release") {
            isMinifyEnabled = false
        }
    }

    // This project uses the Gradle-free on-device layout (java/, res/, AndroidManifest.xml),
    // so point the standard Android source sets at it.
    sourceSets {
        getByName("main") {
            manifest.srcFile("androidstudio/AndroidManifest.xml")
            java.srcDirs("java")
            res.srcDirs("res")
            assets.srcDirs("assets")
        }
    }
}
