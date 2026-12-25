plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

val githubRunNumber = System.getenv("GITHUB_RUN_NUMBER")?.toIntOrNull() ?: 10
val generatedVersionCode = maxOf(3000, 2990 + githubRunNumber)
val stableKeystorePath = System.getenv("OFOQ_KEYSTORE_PATH")

android {
    namespace = "com.ofoq.imagedownloader"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.ofoq.imagedownloader"
        minSdk = 24
        targetSdk = 34
        versionCode = generatedVersionCode
        versionName = "3.0.0"
    }

    buildFeatures {
        buildConfig = true
    }

    signingConfigs {
        create("stableDebug") {
            if (!stableKeystorePath.isNullOrBlank()) {
                val ksFile = file(stableKeystorePath)
                if (!ksFile.isFile || ksFile.length() == 0L) {
                    throw GradleException("OFOQ_KEYSTORE_PATH does not point to a valid non-empty keystore file: $stableKeystorePath")
                }
                val ksPass = System.getenv("OFOQ_KEYSTORE_PASSWORD")
                val kAlias = System.getenv("OFOQ_KEY_ALIAS")
                val kPass = System.getenv("OFOQ_KEY_PASSWORD")
                if (ksPass.isNullOrBlank() || kAlias.isNullOrBlank() || kPass.isNullOrBlank()) {
                    throw GradleException("OFOQ_KEYSTORE_PATH is set, but OFOQ_KEYSTORE_PASSWORD, OFOQ_KEY_ALIAS, or OFOQ_KEY_PASSWORD is missing.")
                }
                storeFile = ksFile
                storePassword = ksPass
                keyAlias = kAlias
                keyPassword = kPass
            }
        }
    }

    buildTypes {
        debug {
            if (!stableKeystorePath.isNullOrBlank()) {
                signingConfig = signingConfigs.getByName("stableDebug")
            }
        }
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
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
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("com.google.android.material:material:1.12.0")
    implementation("androidx.coordinatorlayout:coordinatorlayout:1.2.0")
    implementation("androidx.recyclerview:recyclerview:1.3.2")
    implementation("com.google.mlkit:image-labeling:17.0.9")
}
