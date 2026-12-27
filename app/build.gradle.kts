plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

val buildNo: String = (System.getenv("BUILD_NUMBER") ?: "1")

android {
    namespace = "com.islamws.zimam"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.islamws.zimam"
        minSdk = 26
        targetSdk = 34
        versionCode = buildNo.toIntOrNull() ?: 1
        versionName = "1.0." + buildNo
    }

    signingConfigs {
        create("release") {
            storeFile = file("../keystore/zimam.jks")
            storePassword = "zimam2026"
            keyAlias = "zimam"
            keyPassword = "zimam2026"
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("release")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
    }

    lint {
        abortOnError = false
    }
}

dependencies {
    testImplementation("junit:junit:4.13.2")
}
