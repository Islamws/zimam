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

    // The signing key never lives in this repository. CI decodes it from a repository
    // secret into a temporary file and passes the paths in through the environment.
    val keystorePath: String? = System.getenv("KEYSTORE_PATH")
    val keystorePassword: String? = System.getenv("KEYSTORE_PASSWORD")

    signingConfigs {
        create("release") {
            if (keystorePath != null && keystorePassword != null) {
                storeFile = file(keystorePath)
                storePassword = keystorePassword
                keyAlias = System.getenv("KEYSTORE_ALIAS") ?: "zimam"
                keyPassword = System.getenv("KEY_PASSWORD") ?: keystorePassword
            }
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

    buildFeatures {
        buildConfig = true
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
