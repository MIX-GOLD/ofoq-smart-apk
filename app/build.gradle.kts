plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

val githubRunNumber = System.getenv("GITHUB_RUN_NUMBER")?.toIntOrNull() ?: 1
val generatedVersionCode = maxOf(3018, 3000 + githubRunNumber)
val stableKeystorePath = System.getenv("OFOQ_KEYSTORE_PATH")
    ?.takeIf { it.isNotBlank() }
    ?: throw GradleException("OFOQ_KEYSTORE_PATH is required. Build with the permanent OfoqSmart signing keystore.")
val stableKeystorePassword = System.getenv("OFOQ_KEYSTORE_PASSWORD")
    ?.takeIf { it.isNotBlank() }
    ?: throw GradleException("OFOQ_KEYSTORE_PASSWORD is required.")
val stableKeyAlias = System.getenv("OFOQ_KEY_ALIAS")
    ?.takeIf { it.isNotBlank() }
    ?: throw GradleException("OFOQ_KEY_ALIAS is required.")
val stableKeyPassword = System.getenv("OFOQ_KEY_PASSWORD")
    ?.takeIf { it.isNotBlank() }
    ?: throw GradleException("OFOQ_KEY_PASSWORD is required.")

android {
    namespace = "com.ofoq.imagedownloader"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.ofoq.imagedownloader"
        minSdk = 24
        targetSdk = 34
        versionCode = generatedVersionCode
        versionName = "3.0.18"
    }

    buildFeatures {
        buildConfig = true
    }

    signingConfigs {
        create("stableDebug") {
            val ksFile = file(stableKeystorePath)
            if (!ksFile.isFile || ksFile.length() == 0L) {
                throw GradleException("OFOQ_KEYSTORE_PATH does not point to a valid non-empty keystore file.")
            }
            storeFile = ksFile
            storePassword = stableKeystorePassword
            keyAlias = stableKeyAlias
            keyPassword = stableKeyPassword
        }
    }

    buildTypes {
        debug {
            signingConfig = signingConfigs.getByName("stableDebug")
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
